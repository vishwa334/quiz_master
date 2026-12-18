-- Quiz Master schema v5: bulk member import (CSV preview, commit, one-time credentials).
-- Phase 4 piece 4b (workload 20261218-0007). Never edit this file after it has been applied.

CREATE TABLE member_import (
    id                     BIGSERIAL    PRIMARY KEY,
    organisation_id        BIGINT       NOT NULL REFERENCES organisation (id),
    created_by             BIGINT       NOT NULL REFERENCES users (user_id),
    file_name              VARCHAR(255),
    status                 VARCHAR(20)  NOT NULL CHECK (status IN ('PREVIEWED', 'IMPORTED', 'CANCELLED', 'EXPIRED')),
    total_rows             INT          NOT NULL,
    valid_rows             INT          NOT NULL,
    existing_user_rows     INT          NOT NULL,
    error_rows             INT          NOT NULL,
    created_count          INT          NOT NULL DEFAULT 0,
    added_count            INT          NOT NULL DEFAULT 0,
    skipped_count          INT          NOT NULL DEFAULT 0,
    -- NONE: nothing to download; AVAILABLE: waiting for the one download; DOWNLOADED; EXPIRED (deleted after 24 h)
    credentials_state      VARCHAR(20)  NOT NULL DEFAULT 'NONE'
                           CHECK (credentials_state IN ('NONE', 'AVAILABLE', 'DOWNLOADED', 'EXPIRED')),
    credentials_expires_at TIMESTAMPTZ,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at             TIMESTAMPTZ  NOT NULL,
    committed_at           TIMESTAMPTZ,
    committed_by           BIGINT REFERENCES users (user_id)
);
CREATE INDEX ix_member_import_org ON member_import (organisation_id, id);
CREATE INDEX ix_member_import_status ON member_import (status, expires_at);
CREATE INDEX ix_member_import_credentials ON member_import (credentials_state, credentials_expires_at);

CREATE TABLE member_import_row (
    id                 BIGSERIAL    PRIMARY KEY,
    import_id          BIGINT       NOT NULL REFERENCES member_import (id) ON DELETE CASCADE,
    row_no             INT          NOT NULL,
    outcome            VARCHAR(20)  NOT NULL CHECK (outcome IN ('VALID', 'EXISTING_USER', 'ERROR')),
    -- after commit: CREATED (new account), ADDED (existing user got a membership), SKIPPED (error or became invalid)
    result             VARCHAR(20) CHECK (result IN ('CREATED', 'ADDED', 'SKIPPED')),
    payload            TEXT         NOT NULL,
    errors             TEXT,
    generated_username VARCHAR(100),
    UNIQUE (import_id, row_no)
);
CREATE INDEX ix_member_import_row_outcome ON member_import_row (import_id, outcome, id);

-- Temporary passwords of newly created users, AES-256-GCM encrypted. Deleted by the one download or after 24 h.
CREATE TABLE member_import_credential (
    id           BIGSERIAL    PRIMARY KEY,
    import_id    BIGINT       NOT NULL REFERENCES member_import (id) ON DELETE CASCADE,
    row_no       INT          NOT NULL,
    username     VARCHAR(100) NOT NULL,
    email        VARCHAR(255) NOT NULL,
    password_enc TEXT         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_member_import_credential_import ON member_import_credential (import_id, row_no);
