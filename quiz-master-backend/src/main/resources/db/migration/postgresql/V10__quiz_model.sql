-- Quiz Master schema v10: quiz and question model (categories tree, quiz settings, question bank, options).
-- Phase 6 piece 6b (workload 20261218-0009). Never edit this file after it has been applied.
-- Existing quizzes and questions become platform-owned (organisation "Quiz Master"); the old option1-4/answer columns
-- stay (nullable) for one release, the new code reads only question_option / question_accepted_answer.

-- ---------------------------------------------------------------- platform organisation
ALTER TABLE organisation DROP CONSTRAINT IF EXISTS organisation_type_check;
ALTER TABLE organisation ADD CONSTRAINT organisation_type_check CHECK (type IN ('COLLEGE', 'INDIVIDUAL', 'PLATFORM'));

-- Exactly one PLATFORM organisation. Slug "quiz-master" unless something else already uses it.
CREATE UNIQUE INDEX ux_organisation_one_platform ON organisation (type) WHERE type = 'PLATFORM';

INSERT INTO organisation (type, name, slug, status)
SELECT 'PLATFORM', 'Quiz Master',
       CASE WHEN EXISTS (SELECT 1 FROM organisation WHERE slug = 'quiz-master') THEN 'quiz-master-platform' ELSE 'quiz-master' END,
       'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM organisation WHERE type = 'PLATFORM');

-- ---------------------------------------------------------------- migration report
CREATE TABLE migration_issue (
    id         BIGSERIAL    PRIMARY KEY,
    kind       VARCHAR(60)  NOT NULL,
    ref_type   VARCHAR(30)  NOT NULL,
    ref_id     BIGINT       NOT NULL,
    detail     VARCHAR(500),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_migration_issue_kind ON migration_issue (kind, id);

-- ---------------------------------------------------------------- categories: subject tree (max depth 2)
ALTER TABLE categories
    ADD COLUMN parent_id  BIGINT REFERENCES categories (cat_id),
    ADD COLUMN slug       VARCHAR(80),
    ADD COLUMN status     VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    ADD COLUMN sort_order INT         NOT NULL DEFAULT 0;

UPDATE categories c SET slug = s.slug
FROM (
    SELECT cat_id,
           CASE WHEN row_number() OVER (PARTITION BY base ORDER BY cat_id) > 1 THEN base || '-' || cat_id ELSE base END AS slug
    FROM (
        SELECT cat_id,
               COALESCE(NULLIF(left(trim(BOTH '-' FROM regexp_replace(lower(title), '[^a-z0-9]+', '-', 'g')), 60), ''), 'subject') AS base
        FROM categories
    ) b
) s
WHERE c.cat_id = s.cat_id;

ALTER TABLE categories ALTER COLUMN slug SET NOT NULL;
-- Slug is unique among siblings (top-level subjects share parent 0).
CREATE UNIQUE INDEX ux_categories_slug ON categories (COALESCE(parent_id, 0), slug);
CREATE INDEX idx_categories_parent ON categories (parent_id, sort_order, cat_id);

-- ---------------------------------------------------------------- quizzes
ALTER TABLE quizzes
    ADD COLUMN owner_organisation_id BIGINT REFERENCES organisation (id),
    ADD COLUMN created_by            BIGINT REFERENCES users (user_id),
    ADD COLUMN slug                  VARCHAR(80),
    ADD COLUMN status                VARCHAR(20)   NOT NULL DEFAULT 'DRAFT'
                                     CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    ADD COLUMN visibility            VARCHAR(20)   NOT NULL DEFAULT 'PRIVATE'
                                     CHECK (visibility IN ('PUBLIC', 'PLATFORM_MEMBERS', 'ORGANISATION', 'PRIVATE')),
    ADD COLUMN difficulty            VARCHAR(10)   NOT NULL DEFAULT 'MEDIUM' CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    ADD COLUMN instructions          VARCHAR(5000),
    ADD COLUMN duration_minutes      INT           CHECK (duration_minutes BETWEEN 1 AND 600),
    ADD COLUMN starts_at             TIMESTAMPTZ,
    ADD COLUMN ends_at               TIMESTAMPTZ,
    ADD COLUMN max_attempts          INT           CHECK (max_attempts BETWEEN 1 AND 100),
    ADD COLUMN pass_marks            NUMERIC(8, 2) CHECK (pass_marks >= 0),
    ADD COLUMN negative_marking      BOOLEAN       NOT NULL DEFAULT FALSE,
    ADD COLUMN shuffle_questions     BOOLEAN       NOT NULL DEFAULT FALSE,
    ADD COLUMN shuffle_options       BOOLEAN       NOT NULL DEFAULT FALSE,
    ADD COLUMN price_paise           BIGINT        NOT NULL DEFAULT 0 CHECK (price_paise >= 0),
    ADD COLUMN currency              VARCHAR(3)    NOT NULL DEFAULT 'INR',
    ADD COLUMN published_at          TIMESTAMPTZ,
    ADD COLUMN created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    ADD COLUMN updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    ADD COLUMN version               BIGINT        NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_quizzes_window CHECK (starts_at IS NULL OR ends_at IS NULL OR ends_at > starts_at);

-- Data move: every existing quiz belongs to the platform organisation and stays visible to every logged-in user.
UPDATE quizzes q SET
    owner_organisation_id = (SELECT id FROM organisation WHERE type = 'PLATFORM'),
    status                = CASE WHEN q.is_active THEN 'PUBLISHED' ELSE 'DRAFT' END,
    visibility            = 'PLATFORM_MEMBERS',
    published_at          = CASE WHEN q.is_active THEN now() END,
    duration_minutes      = NULLIF(LEAST(600, (SELECT count(*) FROM questions x WHERE x.quiz_quiz_id = q.quiz_id) * 2), 0);

UPDATE quizzes q SET slug = s.slug
FROM (
    SELECT quiz_id,
           CASE WHEN row_number() OVER (PARTITION BY base ORDER BY quiz_id) > 1 THEN base || '-' || quiz_id ELSE base END AS slug
    FROM (
        SELECT quiz_id,
               CASE WHEN length(b) < 3 THEN 'quiz' ELSE b END AS base
        FROM (
            SELECT quiz_id, left(trim(BOTH '-' FROM regexp_replace(lower(title), '[^a-z0-9]+', '-', 'g')), 70) AS b
            FROM quizzes
        ) t
    ) u
) s
WHERE q.quiz_id = s.quiz_id;

ALTER TABLE quizzes ALTER COLUMN owner_organisation_id SET NOT NULL;
ALTER TABLE quizzes ALTER COLUMN slug SET NOT NULL;
ALTER TABLE quizzes ADD CONSTRAINT ck_quizzes_slug_len CHECK (char_length(slug) BETWEEN 3 AND 80);
CREATE UNIQUE INDEX ux_quizzes_owner_slug ON quizzes (owner_organisation_id, slug);
CREATE INDEX idx_quizzes_owner_status ON quizzes (owner_organisation_id, status, quiz_id);
CREATE INDEX idx_quizzes_owner_creator ON quizzes (owner_organisation_id, created_by, quiz_id);
CREATE INDEX idx_quizzes_status_visibility ON quizzes (status, visibility, quiz_id);

-- ---------------------------------------------------------------- questions (the bank)
ALTER TABLE questions
    ADD COLUMN owner_organisation_id BIGINT REFERENCES organisation (id),
    ADD COLUMN created_by            BIGINT REFERENCES users (user_id),
    ADD COLUMN type                  VARCHAR(20)   NOT NULL DEFAULT 'SINGLE_CHOICE'
                                     CHECK (type IN ('SINGLE_CHOICE', 'MULTIPLE_CHOICE', 'TRUE_FALSE', 'SHORT_ANSWER', 'DESCRIPTIVE')),
    ADD COLUMN marks                 NUMERIC(6, 2) NOT NULL DEFAULT 5 CHECK (marks > 0),
    ADD COLUMN negative_marks        NUMERIC(6, 2) NOT NULL DEFAULT 0 CHECK (negative_marks >= 0),
    ADD COLUMN explanation           VARCHAR(2000),
    ADD COLUMN image_key             VARCHAR(200),
    ADD COLUMN category_id           BIGINT REFERENCES categories (cat_id),
    ADD COLUMN status                VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    ADD COLUMN created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    ADD COLUMN updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now();

UPDATE questions SET owner_organisation_id = (SELECT id FROM organisation WHERE type = 'PLATFORM');
ALTER TABLE questions ALTER COLUMN owner_organisation_id SET NOT NULL;

-- The old columns stay for one release but are no longer required. quiz_quiz_id keeps its value (reference only) and
-- loses its cascading foreign key: a bank question is shared by many quizzes through quiz_question.
ALTER TABLE questions ALTER COLUMN answer DROP NOT NULL;
ALTER TABLE questions DROP CONSTRAINT IF EXISTS questions_quiz_quiz_id_fkey;

CREATE INDEX idx_questions_owner_status ON questions (owner_organisation_id, status, ques_id);
CREATE INDEX idx_questions_owner_creator ON questions (owner_organisation_id, created_by, ques_id);
CREATE INDEX idx_questions_category ON questions (category_id) WHERE category_id IS NOT NULL;

CREATE TABLE question_option (
    id          BIGSERIAL     PRIMARY KEY,
    question_id BIGINT        NOT NULL REFERENCES questions (ques_id) ON DELETE CASCADE,
    position    INT           NOT NULL CHECK (position BETWEEN 1 AND 10),
    text        VARCHAR(1000) NOT NULL,
    is_correct  BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_question_option_position UNIQUE (question_id, position)
);

CREATE TABLE question_accepted_answer (
    id             BIGSERIAL    PRIMARY KEY,
    question_id    BIGINT       NOT NULL REFERENCES questions (ques_id) ON DELETE CASCADE,
    answer         VARCHAR(255) NOT NULL,
    case_sensitive BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_question_accepted_answer_question ON question_accepted_answer (question_id);

CREATE TABLE quiz_question (
    id             BIGSERIAL     PRIMARY KEY,
    quiz_id        BIGINT        NOT NULL REFERENCES quizzes (quiz_id) ON DELETE CASCADE,
    question_id    BIGINT        NOT NULL REFERENCES questions (ques_id) ON DELETE CASCADE,
    position       INT           NOT NULL,
    marks_override NUMERIC(6, 2) CHECK (marks_override > 0),
    CONSTRAINT uq_quiz_question UNIQUE (quiz_id, question_id)
);
CREATE INDEX idx_quiz_question_order ON quiz_question (quiz_id, position, question_id);
CREATE INDEX idx_quiz_question_question ON quiz_question (question_id);

-- ---------------------------------------------------------------- data move: options, correct answers, quiz links
-- The old answer is "option1".."option4" (the position of the correct option). An answer that is the text of an option
-- is accepted too (trimmed, case-sensitive). Option positions are kept as they were (an empty option leaves a gap), so
-- the legacy 4-field shape is rebuilt exactly.
CREATE TEMPORARY TABLE tmp_correct ON COMMIT DROP AS
SELECT q.ques_id,
       COALESCE(
           (SELECT v.pos FROM (VALUES (1, q.option1), (2, q.option2), (3, q.option3), (4, q.option4)) v(pos, txt)
            WHERE v.pos = CASE WHEN btrim(q.answer) ~ '^option[1-4]$' THEN substring(btrim(q.answer) FROM 7)::int END
              AND v.txt IS NOT NULL AND btrim(v.txt) <> ''),
           (SELECT min(v.pos) FROM (VALUES (1, q.option1), (2, q.option2), (3, q.option3), (4, q.option4)) v(pos, txt)
            WHERE v.txt IS NOT NULL AND btrim(v.txt) <> '' AND btrim(v.txt) = btrim(q.answer))
       ) AS pos
FROM questions q;

INSERT INTO question_option (question_id, position, text, is_correct)
SELECT q.ques_id, v.pos, v.txt, (c.pos IS NOT NULL AND c.pos = v.pos)
FROM questions q
JOIN tmp_correct c ON c.ques_id = q.ques_id
CROSS JOIN LATERAL (VALUES (1, q.option1), (2, q.option2), (3, q.option3), (4, q.option4)) v(pos, txt)
WHERE v.txt IS NOT NULL AND btrim(v.txt) <> '';

INSERT INTO migration_issue (kind, ref_type, ref_id, detail)
SELECT 'QUESTION_ANSWER_UNMATCHED', 'QUESTION', q.ques_id,
       'No option matches the answer "' || left(COALESCE(q.answer, ''), 100) || '"; the question was archived'
FROM questions q JOIN tmp_correct c ON c.ques_id = q.ques_id
WHERE c.pos IS NULL;

UPDATE questions q SET status = 'ARCHIVED' FROM tmp_correct c WHERE c.ques_id = q.ques_id AND c.pos IS NULL;

INSERT INTO quiz_question (quiz_id, question_id, position)
SELECT quiz_quiz_id, ques_id, row_number() OVER (PARTITION BY quiz_quiz_id ORDER BY ques_id)
FROM questions
WHERE quiz_quiz_id IS NOT NULL;

-- ---------------------------------------------------------------- question CSV import (preview, then commit)
CREATE TABLE question_import (
    id              BIGSERIAL    PRIMARY KEY,
    organisation_id BIGINT       NOT NULL REFERENCES organisation (id),
    created_by      BIGINT       NOT NULL REFERENCES users (user_id),
    file_name       VARCHAR(255),
    status          VARCHAR(20)  NOT NULL CHECK (status IN ('PREVIEWED', 'IMPORTED', 'CANCELLED', 'EXPIRED')),
    total_rows      INT          NOT NULL,
    valid_rows      INT          NOT NULL,
    error_rows      INT          NOT NULL,
    created_count   INT          NOT NULL DEFAULT 0,
    skipped_count   INT          NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at      TIMESTAMPTZ  NOT NULL,
    committed_at    TIMESTAMPTZ,
    committed_by    BIGINT REFERENCES users (user_id)
);
CREATE INDEX ix_question_import_org ON question_import (organisation_id, id);
CREATE INDEX ix_question_import_status ON question_import (status, expires_at);

CREATE TABLE question_import_row (
    id        BIGSERIAL PRIMARY KEY,
    import_id BIGINT    NOT NULL REFERENCES question_import (id) ON DELETE CASCADE,
    row_no    INT       NOT NULL,
    outcome   VARCHAR(20) NOT NULL CHECK (outcome IN ('VALID', 'ERROR')),
    result    VARCHAR(20) CHECK (result IN ('CREATED', 'SKIPPED')),
    payload   TEXT      NOT NULL,
    errors    TEXT,
    UNIQUE (import_id, row_no)
);
CREATE INDEX ix_question_import_row_outcome ON question_import_row (import_id, outcome, id);
