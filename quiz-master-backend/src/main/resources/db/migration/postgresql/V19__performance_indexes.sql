-- Phase 14d: indexes found by EXPLAIN (ANALYZE, BUFFERS) on a large seeded copy (200,000 attempts, 100,000 emails, 20,000 students).
-- See docs/quiz-master-audit/PERFORMANCE_REPORT.md for the plans before and after each index.
--
-- 1. Text search ("contains") in the admin lists and in the report pickers.
--    The pages search with  lower(column) like '%text%'  which no ordinary index can serve, so every search read the whole table
--    (email outbox: 100,000 rows, 0.5 to 0.8 s). A trigram index (extension pg_trgm) serves it. The extension is installed in its own
--    schema "ext" (not the application's schema) so that dropping and re-creating the application schema, which the integration
--    tests do, does not drop the shared extension and the indexes can always name their operator class as ext.gin_trgm_ops.
CREATE SCHEMA IF NOT EXISTS ext;
CREATE EXTENSION IF NOT EXISTS pg_trgm SCHEMA ext;

CREATE INDEX IF NOT EXISTS ix_email_outbox_to_trgm ON email_outbox USING gin (lower(to_address) ext.gin_trgm_ops);
CREATE INDEX IF NOT EXISTS ix_email_outbox_subject_trgm ON email_outbox USING gin (lower(subject) ext.gin_trgm_ops);

CREATE INDEX IF NOT EXISTS ix_users_username_trgm ON users USING gin (lower(username) ext.gin_trgm_ops);
CREATE INDEX IF NOT EXISTS ix_users_email_trgm ON users USING gin (lower(email) ext.gin_trgm_ops);
CREATE INDEX IF NOT EXISTS ix_users_name_trgm ON users USING gin (lower(coalesce(first_name, '') || ' ' || coalesce(last_name, '')) ext.gin_trgm_ops);
CREATE INDEX IF NOT EXISTS ix_users_first_name_trgm ON users USING gin (lower(first_name) ext.gin_trgm_ops);
CREATE INDEX IF NOT EXISTS ix_users_last_name_trgm ON users USING gin (lower(last_name) ext.gin_trgm_ops);

CREATE INDEX IF NOT EXISTS ix_membership_regno_trgm ON membership USING gin (lower(registration_no) ext.gin_trgm_ops);

-- 2. Dashboards: every dashboard adds up the finished attempts of a time window (30 days by default) several ways (totals, top quizzes,
--    top colleges, a daily series). They read the whole window of the 200,000-row attempt table (150 to 215 ms each, six of them per
--    refresh). This covering index lets each of them be answered from the index alone. It holds only finished attempts, so starting
--    an attempt and saving answers do not touch it; it is written once, when the attempt is submitted.
CREATE INDEX IF NOT EXISTS idx_quiz_attempt_finished_cover ON quiz_attempt (started_at)
    INCLUDE (quiz_id, organisation_id, status, percentage, score, max_score, passed)
    WHERE status <> 'IN_PROGRESS';
