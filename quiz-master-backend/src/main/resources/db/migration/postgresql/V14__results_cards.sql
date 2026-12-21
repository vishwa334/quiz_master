-- Quiz Master schema v14: results, report cards, certificates.
-- Phase 9 (workload 20261219-0012). Never edit this file after it has been applied.
-- Adds: profile photo and college logo, the grade scale, quiz settings for grades and answer review, a frozen percentage / grade /
-- verification code on every published attempt (existing published attempts are filled in below), and certificates.

-- ---------------------------------------------------------------- profile photo and college logo
-- Photos and logos are ordinary media_asset rows (same validation and storage). "purpose" keeps them out of the media libraries
-- (the admin library and the creator library only list LIBRARY images).
ALTER TABLE media_asset ADD COLUMN purpose VARCHAR(20) NOT NULL DEFAULT 'LIBRARY'
    CHECK (purpose IN ('LIBRARY', 'PROFILE_PHOTO', 'ORG_LOGO'));
ALTER TABLE users ADD COLUMN photo_media_id BIGINT REFERENCES media_asset (id) ON DELETE SET NULL;
ALTER TABLE organisation ADD COLUMN logo_media_id BIGINT REFERENCES media_asset (id) ON DELETE SET NULL;
CREATE INDEX idx_users_photo_media ON users (photo_media_id) WHERE photo_media_id IS NOT NULL;
CREATE INDEX idx_organisation_logo_media ON organisation (logo_media_id) WHERE logo_media_id IS NOT NULL;

-- ---------------------------------------------------------------- grade scale
-- One row per organisation that changed its scale; the single row with organisation_id NULL is the platform default.
-- bands: [{"grade":"A+","minPercent":90}, ...] sorted from the highest minPercent down; the last band starts at 0.
CREATE TABLE grade_scale (
    id              BIGSERIAL    PRIMARY KEY,
    organisation_id BIGINT       UNIQUE REFERENCES organisation (id),
    bands           JSONB        NOT NULL CHECK (jsonb_typeof(bands) = 'array' AND jsonb_array_length(bands) BETWEEN 1 AND 12),
    updated_by      BIGINT       REFERENCES users (user_id),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
-- UNIQUE ignores NULLs, so this keeps the platform default to exactly one row
CREATE UNIQUE INDEX ux_grade_scale_default ON grade_scale ((1)) WHERE organisation_id IS NULL;

INSERT INTO grade_scale (organisation_id, bands) VALUES (NULL,
    '[{"grade":"A+","minPercent":90},{"grade":"A","minPercent":80},{"grade":"B","minPercent":70},{"grade":"C","minPercent":60},{"grade":"D","minPercent":50},{"grade":"F","minPercent":0}]'::jsonb);

-- ---------------------------------------------------------------- quiz settings
-- show_grades: false = results of this quiz show marks, percentage and pass/fail but no grade letter.
-- review_mode: what a student may review once the result is published (SCORE_ONLY: nothing; MY_ANSWERS: own answers and marks; FULL: plus correct answers and explanations).
ALTER TABLE quizzes ADD COLUMN show_grades BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE quizzes ADD COLUMN review_mode VARCHAR(20) NOT NULL DEFAULT 'FULL'
    CHECK (review_mode IN ('SCORE_ONLY', 'MY_ANSWERS', 'FULL'));

-- ---------------------------------------------------------------- published attempts: percentage, grade, verification code
-- Assigned (and frozen) when the attempt is published. The grade is the one of the scale in force at that moment.
ALTER TABLE quiz_attempt ADD COLUMN verification_code VARCHAR(16);
ALTER TABLE quiz_attempt ADD COLUMN grade VARCHAR(5);
ALTER TABLE quiz_attempt ADD COLUMN percentage NUMERIC(5, 2);
CREATE UNIQUE INDEX ux_quiz_attempt_verification ON quiz_attempt (verification_code) WHERE verification_code IS NOT NULL;

-- Backfill: every PUBLISHED attempt gets a code (QM-XXXX-XXXX from an alphabet without look-alike characters), its
-- percentage (0 when the quiz had no marks) and the grade of the platform default scale (none when the maximum is 0).
CREATE FUNCTION pg_temp.new_verification_code() RETURNS TEXT AS $f$
DECLARE
    alphabet CONSTANT TEXT := '23456789ABCDEFGHJKMNPQRSTVWXYZ';
    hex      TEXT := replace(gen_random_uuid()::text, '-', '');
    body     TEXT := '';
    i        INT;
BEGIN
    FOR i IN 1..8 LOOP
        body := body || substr(alphabet, (get_byte(decode(substr(hex, 2 * i - 1, 2), 'hex'), 0) % 30) + 1, 1);
    END LOOP;
    RETURN 'QM-' || substr(body, 1, 4) || '-' || substr(body, 5, 4);
END;
$f$ LANGUAGE plpgsql;

DO $backfill$
DECLARE
    scale  JSONB;
    r      RECORD;
    code   TEXT;
    pct    NUMERIC(5, 2);
    letter TEXT;
BEGIN
    SELECT bands INTO scale FROM grade_scale WHERE organisation_id IS NULL;
    FOR r IN SELECT id, score, max_score FROM quiz_attempt WHERE status = 'PUBLISHED' AND verification_code IS NULL ORDER BY id LOOP
        LOOP
            code := pg_temp.new_verification_code();
            EXIT WHEN NOT EXISTS (SELECT 1 FROM quiz_attempt WHERE verification_code = code);
        END LOOP;
        IF r.max_score IS NULL OR r.max_score <= 0 THEN
            pct := 0;
            letter := NULL;
        ELSE
            pct := least(100, greatest(0, round(COALESCE(r.score, 0) / r.max_score * 100, 2)));
            SELECT b ->> 'grade' INTO letter
              FROM jsonb_array_elements(scale) WITH ORDINALITY AS t (b, n)
             WHERE (b ->> 'minPercent')::numeric <= pct
             ORDER BY n LIMIT 1;
        END IF;
        UPDATE quiz_attempt SET verification_code = code, percentage = pct, grade = letter WHERE id = r.id;
    END LOOP;
END
$backfill$;

-- ---------------------------------------------------------------- certificates
-- ISSUED to REVOKED only (a new row may be issued for the same attempt after a revoke). user_id and organisation_id are copied
-- from the attempt so "my certificates" and the staff scope need no join.
CREATE TABLE certificate (
    id                BIGSERIAL    PRIMARY KEY,
    attempt_id        BIGINT       NOT NULL REFERENCES quiz_attempt (id),
    user_id           BIGINT       NOT NULL REFERENCES users (user_id),
    organisation_id   BIGINT       NOT NULL REFERENCES organisation (id),
    verification_code VARCHAR(16)  NOT NULL UNIQUE,
    issued_by         BIGINT       REFERENCES users (user_id),
    issued_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    status            VARCHAR(10)  NOT NULL CHECK (status IN ('ISSUED', 'REVOKED')),
    revoked_by        BIGINT       REFERENCES users (user_id),
    revoked_at        TIMESTAMPTZ,
    revoke_reason     VARCHAR(500),
    CONSTRAINT ck_certificate_revoked CHECK ((status = 'REVOKED') = (revoked_at IS NOT NULL))
);
-- at most one live certificate per attempt (two quick "issue" clicks cannot create two)
CREATE UNIQUE INDEX ux_certificate_active ON certificate (attempt_id) WHERE status = 'ISSUED';
CREATE INDEX idx_certificate_attempt ON certificate (attempt_id);
-- "my certificates" (newest first)
CREATE INDEX idx_certificate_user ON certificate (user_id, id DESC);
CREATE INDEX idx_certificate_org ON certificate (organisation_id, id DESC);

-- ---------------------------------------------------------------- result reports
-- staff results of one quiz and one student's results: published / evaluated attempts only
CREATE INDEX idx_quiz_attempt_results ON quiz_attempt (quiz_id, id) WHERE status IN ('EVALUATED', 'PUBLISHED');
CREATE INDEX idx_quiz_attempt_org_user ON quiz_attempt (organisation_id, user_id, id DESC);
