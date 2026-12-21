-- Quiz Master schema v12: public quiz landing pages (discover, share, SEO).
-- Phase 7 (workload 20261218-0010). Never edit this file after it has been applied.

-- ---------------------------------------------------------------- public link of a quiz
-- public_slug is the {slug} of /quiz/{slug}: unique across the platform, set when a quiz is PUBLIC and PUBLISHED and kept
-- afterwards so a shared link stays reserved. public_slug_changed_at is NULL until the owner changes the link (30-day rule).
ALTER TABLE quizzes
    ADD COLUMN public_slug            VARCHAR(80),
    ADD COLUMN public_slug_changed_at TIMESTAMPTZ,
    ADD COLUMN featured_rank          INT,
    ADD CONSTRAINT ck_quizzes_public_slug_len CHECK (public_slug IS NULL OR char_length(public_slug) BETWEEN 3 AND 80),
    ADD CONSTRAINT ck_quizzes_featured_rank CHECK (featured_rank IS NULL OR featured_rank BETWEEN 1 AND 12);

-- Quizzes that are already PUBLIC and PUBLISHED get their public link from their own slug; a clash gets "-<quiz id>".
UPDATE quizzes q SET public_slug = s.slug
FROM (
    SELECT quiz_id,
           CASE WHEN row_number() OVER (PARTITION BY slug ORDER BY quiz_id) > 1
                THEN left(slug, 70) || '-' || quiz_id ELSE slug END AS slug
    FROM quizzes
    WHERE status = 'PUBLISHED' AND visibility = 'PUBLIC'
) s
WHERE q.quiz_id = s.quiz_id;

CREATE UNIQUE INDEX ux_quizzes_public_slug ON quizzes (public_slug) WHERE public_slug IS NOT NULL;
-- explore and "latest" lists: only public published quizzes, newest first
CREATE INDEX idx_quizzes_public_latest ON quizzes (published_at DESC, quiz_id DESC)
    WHERE status = 'PUBLISHED' AND visibility = 'PUBLIC';
-- admin pinned quizzes, in pin order
CREATE INDEX idx_quizzes_featured ON quizzes (featured_rank, quiz_id) WHERE featured_rank IS NOT NULL;

-- Old public links: they redirect (301) to the quiz's current link and can never be taken by another quiz.
CREATE TABLE quiz_slug_history (
    old_slug   VARCHAR(80) PRIMARY KEY,
    quiz_id    BIGINT      NOT NULL REFERENCES quizzes (quiz_id) ON DELETE CASCADE,
    changed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_quiz_slug_history_quiz ON quiz_slug_history (quiz_id);

-- ---------------------------------------------------------------- popularity: attempts in the last 30 days
-- attempt_datetime is free text ("2026-12-18 10:00:00", Asia/Kolkata). attempted_at is the real timestamp; rows whose text
-- cannot be read stay NULL (they simply do not count as recent). New attempts get it from the application (and the default).
ALTER TABLE quiz_results ADD COLUMN attempted_at TIMESTAMPTZ;

CREATE FUNCTION pg_temp.parse_attempt(txt TEXT) RETURNS TIMESTAMPTZ LANGUAGE plpgsql AS $$
BEGIN
    IF txt IS NULL THEN
        RETURN NULL;
    END IF;
    txt := btrim(txt);
    IF txt ~ '^\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}(:?\d{2})?)$' THEN
        RETURN txt::timestamptz;                                          -- carries its own zone
    ELSIF txt ~ '^\d{4}-\d{2}-\d{2}([ T]\d{2}:\d{2}(:\d{2}(\.\d+)?)?)?$' THEN
        RETURN replace(txt, 'T', ' ')::timestamp AT TIME ZONE 'Asia/Kolkata'; -- how the application wrote it
    END IF;
    RETURN NULL;
EXCEPTION WHEN OTHERS THEN
    RETURN NULL;                                                          -- for example 2026-13-45
END
$$;

UPDATE quiz_results SET attempted_at = pg_temp.parse_attempt(attempt_datetime) WHERE attempt_datetime IS NOT NULL;
ALTER TABLE quiz_results ALTER COLUMN attempted_at SET DEFAULT now();

CREATE INDEX idx_quiz_results_quiz_attempted ON quiz_results (quiz_quiz_id, attempted_at);
CREATE INDEX idx_quiz_results_attempted ON quiz_results (attempted_at, quiz_quiz_id) WHERE attempted_at IS NOT NULL;
