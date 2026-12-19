-- Quiz Master schema v17: learning content (tutorials, blogs, PDF notes).
-- Phase 12 (workload 20261219-0015). Never edit this file after it has been applied.
-- Adds: learning items with a review state machine, department targeting, related quizzes, PDF note files, pending revisions of
-- published public items, slug history, download log, full-text search (generated tsvector + GIN) and two new media purposes.
-- Nothing that exists today changes behaviour: only the media_asset.purpose check gains two values.

-- ---------------------------------------------------------------- media purposes
-- LEARNING_COVER: cover images of learning items; LEARNING_THUMB: first-page thumbnails of PDF notes. Both stay out of the media libraries.
ALTER TABLE media_asset DROP CONSTRAINT IF EXISTS media_asset_purpose_check;
ALTER TABLE media_asset ADD CONSTRAINT media_asset_purpose_check
    CHECK (purpose IN ('LIBRARY', 'PROFILE_PHOTO', 'ORG_LOGO', 'LEARNING_COVER', 'LEARNING_THUMB'));
-- Media quota per college is the sum of its files.
CREATE INDEX ix_media_asset_org ON media_asset (organisation_id) WHERE organisation_id IS NOT NULL;

-- ---------------------------------------------------------------- learning_item
-- status: DRAFT -> IN_REVIEW -> PUBLISHED | REJECTED; REJECTED -> DRAFT; PUBLISHED -> UNPUBLISHED -> DRAFT | PUBLISHED | IN_REVIEW;
-- any -> ARCHIVED; admin take-down: any -> TAKEN_DOWN (status_before_takedown remembers where to go back to).
-- owner_type PLATFORM / CREATOR content is always PUBLIC; COLLEGE content is COLLEGE or DEPARTMENT wide (the service enforces who may use which).
-- search_vector covers title (A), summary (B) and the text of the body (C); it is generated, never written by the application.
CREATE TABLE learning_item (
    id                     BIGSERIAL    PRIMARY KEY,
    kind                   VARCHAR(10)  NOT NULL CHECK (kind IN ('TUTORIAL', 'BLOG', 'NOTE')),
    owner_type             VARCHAR(10)  NOT NULL CHECK (owner_type IN ('PLATFORM', 'CREATOR', 'COLLEGE')),
    organisation_id        BIGINT       NOT NULL REFERENCES organisation (id),
    author_user_id         BIGINT       NOT NULL REFERENCES users (user_id),
    title                  VARCHAR(200) NOT NULL,
    slug                   VARCHAR(80)  NOT NULL,
    summary                VARCHAR(500),
    body_html              TEXT,
    video_url              VARCHAR(300),
    category_id            BIGINT       REFERENCES categories (cat_id),
    tags                   TEXT[]       NOT NULL DEFAULT '{}',
    cover_media_id         BIGINT       REFERENCES media_asset (id) ON DELETE SET NULL,
    difficulty             VARCHAR(10)  CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    reading_minutes        INTEGER      CHECK (reading_minutes IS NULL OR reading_minutes > 0),
    visibility             VARCHAR(12)  NOT NULL CHECK (visibility IN ('PUBLIC', 'COLLEGE', 'DEPARTMENT')),
    status                 VARCHAR(12)  NOT NULL DEFAULT 'DRAFT'
                           CHECK (status IN ('DRAFT', 'IN_REVIEW', 'PUBLISHED', 'REJECTED', 'UNPUBLISHED', 'ARCHIVED', 'TAKEN_DOWN')),
    review_note            VARCHAR(500),
    submitted_at           TIMESTAMPTZ,
    published_at           TIMESTAMPTZ,
    taken_down_reason      VARCHAR(500),
    status_before_takedown VARCHAR(12),
    view_count             BIGINT       NOT NULL DEFAULT 0 CHECK (view_count >= 0),
    download_count         BIGINT       NOT NULL DEFAULT 0 CHECK (download_count >= 0),
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version                BIGINT       NOT NULL DEFAULT 0,
    search_vector          TSVECTOR GENERATED ALWAYS AS (
        setweight(to_tsvector('english'::regconfig, coalesce(title, '')), 'A')
        || setweight(to_tsvector('english'::regconfig, coalesce(summary, '')), 'B')
        || setweight(to_tsvector('english'::regconfig, regexp_replace(coalesce(body_html, ''), '<[^>]*>', ' ', 'g')), 'C')
    ) STORED,
    CONSTRAINT ux_learning_item_slug UNIQUE (kind, slug),
    CHECK (owner_type = 'COLLEGE' OR visibility = 'PUBLIC'),
    CHECK (status <> 'PUBLISHED' OR published_at IS NOT NULL),
    CHECK (status <> 'TAKEN_DOWN' OR taken_down_reason IS NOT NULL)
);
CREATE INDEX ix_learning_search ON learning_item USING GIN (search_vector);
CREATE INDEX ix_learning_tags ON learning_item USING GIN (tags);
CREATE INDEX ix_learning_live ON learning_item (kind, visibility, published_at DESC, id DESC) WHERE status = 'PUBLISHED';
CREATE INDEX ix_learning_category ON learning_item (category_id) WHERE status = 'PUBLISHED';
CREATE INDEX ix_learning_org ON learning_item (organisation_id, id DESC);
CREATE INDEX ix_learning_author ON learning_item (author_user_id, id DESC);
CREATE INDEX ix_learning_review ON learning_item (submitted_at, id) WHERE status = 'IN_REVIEW';
CREATE INDEX ix_learning_status ON learning_item (status, id DESC);

-- Old slugs keep working as redirects and can never be taken by another item of the same kind.
CREATE TABLE learning_slug_history (
    kind     VARCHAR(10) NOT NULL,
    old_slug VARCHAR(80) NOT NULL,
    item_id  BIGINT      NOT NULL REFERENCES learning_item (id) ON DELETE CASCADE,
    PRIMARY KEY (kind, old_slug)
);
CREATE INDEX ix_learning_slug_history_item ON learning_slug_history (item_id);

-- DEPARTMENT content: the departments (of the owning college) that may read it.
CREATE TABLE learning_item_department (
    item_id       BIGINT NOT NULL REFERENCES learning_item (id) ON DELETE CASCADE,
    department_id BIGINT NOT NULL REFERENCES department (id),
    PRIMARY KEY (item_id, department_id)
);
CREATE INDEX ix_learning_item_department_dept ON learning_item_department (department_id);

-- Related quizzes shown on the item.
CREATE TABLE learning_item_quiz (
    item_id BIGINT NOT NULL REFERENCES learning_item (id) ON DELETE CASCADE,
    quiz_id BIGINT NOT NULL REFERENCES quizzes (quiz_id),
    PRIMARY KEY (item_id, quiz_id)
);
CREATE INDEX ix_learning_item_quiz_quiz ON learning_item_quiz (quiz_id);

-- ---------------------------------------------------------------- learning_note_file (the PDF of a NOTE)
-- One file per note; replacing it keeps the row (and the item's counters) and counts the replacement. The bytes live in the
-- StorageService under storage_key (a random UUID + ".pdf"), never in media_asset, so only the download endpoint can serve them.
CREATE TABLE learning_note_file (
    item_id            BIGINT       PRIMARY KEY REFERENCES learning_item (id) ON DELETE CASCADE,
    storage_key        VARCHAR(80)  NOT NULL UNIQUE,
    original_name      VARCHAR(255),
    size_bytes         BIGINT       NOT NULL CHECK (size_bytes > 0),
    page_count         INTEGER      CHECK (page_count IS NULL OR page_count > 0),
    thumbnail_media_id BIGINT       REFERENCES media_asset (id) ON DELETE SET NULL,
    sha256             VARCHAR(64)  NOT NULL,
    uploaded_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    replaced_count     INTEGER      NOT NULL DEFAULT 0 CHECK (replaced_count >= 0)
);

-- ---------------------------------------------------------------- learning_item_revision
-- An edit of a PUBLISHED public item that needs review: the live version stays visible until the revision is approved.
-- At most one PENDING revision per item. file_* columns hold a replacement PDF and cover_media_id a replacement cover image waiting for the same review.
-- status: PENDING -> APPROVED | REJECTED | DISCARDED (author withdrew it) | MERGED (item left PUBLISHED, the edit moved into the item).
CREATE TABLE learning_item_revision (
    id                      BIGSERIAL    PRIMARY KEY,
    item_id                 BIGINT       NOT NULL REFERENCES learning_item (id) ON DELETE CASCADE,
    status                  VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'DISCARDED', 'MERGED')),
    title                   VARCHAR(200) NOT NULL,
    summary                 VARCHAR(500),
    body_html               TEXT,
    video_url               VARCHAR(300),
    reading_minutes         INTEGER,
    file_storage_key        VARCHAR(80),
    file_original_name      VARCHAR(255),
    file_size_bytes         BIGINT,
    file_page_count         INTEGER,
    file_thumbnail_media_id BIGINT       REFERENCES media_asset (id) ON DELETE SET NULL,
    file_sha256             VARCHAR(64),
    cover_media_id          BIGINT       REFERENCES media_asset (id) ON DELETE SET NULL,
    submitted_by            BIGINT       NOT NULL REFERENCES users (user_id),
    submitted_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_by              BIGINT       REFERENCES users (user_id),
    decided_at              TIMESTAMPTZ,
    review_note             VARCHAR(500)
);
CREATE UNIQUE INDEX ux_learning_revision_pending ON learning_item_revision (item_id) WHERE status = 'PENDING';
CREATE INDEX ix_learning_revision_queue ON learning_item_revision (submitted_at, id) WHERE status = 'PENDING';

-- ---------------------------------------------------------------- learning_download
-- One row per counted download (user_id empty when the person was not signed in); learning_item.download_count is the cheap total.
CREATE TABLE learning_download (
    id      BIGSERIAL   PRIMARY KEY,
    item_id BIGINT      NOT NULL REFERENCES learning_item (id) ON DELETE CASCADE,
    user_id BIGINT      REFERENCES users (user_id),
    at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_learning_download_item ON learning_download (item_id, at DESC);
