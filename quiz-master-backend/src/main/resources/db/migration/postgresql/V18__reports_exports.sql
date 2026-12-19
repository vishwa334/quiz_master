-- Quiz Master schema v18: dashboards, reports and exports, platform settings, small gaps of phases 10 and 12.
-- Phase 13 (workload 20261219-0016). Never edit this file after it has been applied.

-- ---------------------------------------------------------------- change of the person's own email address
-- The new address waits here until the link sent to it is used; only then does users.email change (and the person is verified again).
ALTER TABLE users ADD COLUMN pending_email VARCHAR(255);
ALTER TABLE users ADD COLUMN pending_email_at TIMESTAMPTZ;

ALTER TABLE auth_token DROP CONSTRAINT IF EXISTS auth_token_purpose_check;
ALTER TABLE auth_token ADD CONSTRAINT auth_token_purpose_check CHECK (purpose IN ('PASSWORD_RESET', 'EMAIL_VERIFY', 'EMAIL_CHANGE'));

-- ---------------------------------------------------------------- background exports
-- One report export asked for by one person. QUEUED -> RUNNING -> DONE | FAILED, DONE -> EXPIRED (files are kept 7 days).
-- scope is the caller's scope when the job was queued (kind, college, departments), so the job never reads more than the caller could.
CREATE TABLE export_job (
    id          BIGSERIAL    PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
    report_key  VARCHAR(40)  NOT NULL,
    filters     JSONB        NOT NULL DEFAULT '{}'::jsonb,
    scope       JSONB        NOT NULL,
    format      VARCHAR(5)   NOT NULL CHECK (format IN ('CSV', 'XLSX', 'PDF')),
    status      VARCHAR(10)  NOT NULL DEFAULT 'QUEUED' CHECK (status IN ('QUEUED', 'RUNNING', 'DONE', 'FAILED', 'EXPIRED')),
    row_count   BIGINT,
    storage_key VARCHAR(80),
    size_bytes  BIGINT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    started_at  TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    expires_at  TIMESTAMPTZ,
    error       VARCHAR(500),
    CONSTRAINT ck_export_job_done CHECK (status <> 'DONE' OR (storage_key IS NOT NULL AND expires_at IS NOT NULL))
);
-- "my exports" (newest first)
CREATE INDEX ix_export_job_user ON export_job (user_id, id DESC);
-- the runner: the oldest queued job, and running jobs that may have been left behind by a crash
CREATE INDEX ix_export_job_queue ON export_job (id) WHERE status IN ('QUEUED', 'RUNNING');
-- the hourly clean-up of expired files
CREATE INDEX ix_export_job_expiry ON export_job (expires_at) WHERE status = 'DONE';

-- ---------------------------------------------------------------- time-range indexes of the platform-wide dashboards
-- attempts, sign-ups and emails per day over a period (the other tables the dashboards read already have a time index)
CREATE INDEX idx_quiz_attempt_started ON quiz_attempt (started_at);
CREATE INDEX idx_users_created ON users (created_at);
CREATE INDEX ix_email_outbox_created ON email_outbox (created_at);

-- ---------------------------------------------------------------- learning: removing a cover of a published public item goes through review like any edit
ALTER TABLE learning_item_revision ADD COLUMN remove_cover BOOLEAN NOT NULL DEFAULT FALSE;
