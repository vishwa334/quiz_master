-- Quiz Master schema v15: email and notifications.
-- Phase 10 (workload 20261219-0013). Never edit this file after it has been applied.
-- Adds: PDF attachments on outbox emails, one-time tokens (password reset, email verification), users.email_verified_at,
-- admin-editable email templates with history, notification preferences, exam reminder runs, the public contact form,
-- and the platform settings of this phase. Nothing that exists today changes behaviour: every new setting defaults to it.

-- ---------------------------------------------------------------- outbox: skipped sends and attachments
-- A send the recipient switched off is kept in the log as SKIPPED_PREFERENCE (final state, never sent).
ALTER TABLE email_outbox DROP CONSTRAINT IF EXISTS email_outbox_status_check;
ALTER TABLE email_outbox ADD CONSTRAINT email_outbox_status_check
    CHECK (status IN ('QUEUED', 'SENDING', 'RETRYING', 'SENT', 'FAILED', 'CANCELLED', 'SKIPPED_PREFERENCE'));

-- Which PDF an email carries. The bytes are NOT stored: the dispatcher builds the PDF from (kind, ref_id) at send time.
-- kind RESULT_CARD: ref_id is a quiz_attempt id. kind CERTIFICATE: ref_id is a certificate id.
CREATE TABLE email_attachment (
    id           BIGSERIAL    PRIMARY KEY,
    outbox_id    BIGINT       NOT NULL REFERENCES email_outbox (id) ON DELETE CASCADE,
    filename     VARCHAR(200) NOT NULL,
    content_type VARCHAR(100) NOT NULL DEFAULT 'application/pdf',
    kind         VARCHAR(20)  NOT NULL CHECK (kind IN ('RESULT_CARD', 'CERTIFICATE')),
    ref_id       BIGINT       NOT NULL
);
CREATE INDEX ix_email_attachment_outbox ON email_attachment (outbox_id);

-- DEV provider: what it "sent" as attachments (the real providers deliver them).
CREATE TABLE dev_mailbox_attachment (
    id           BIGSERIAL    PRIMARY KEY,
    mailbox_id   BIGINT       NOT NULL REFERENCES dev_mailbox (id) ON DELETE CASCADE,
    filename     VARCHAR(200) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes   INT          NOT NULL,
    content      BYTEA        NOT NULL
);
CREATE INDEX ix_dev_mailbox_attachment_mailbox ON dev_mailbox_attachment (mailbox_id);

-- ---------------------------------------------------------------- one-time tokens
-- Only the SHA-256 hash (hex) of a token is stored; the token itself exists only in the email link. Single use; asking for a new
-- token of the same purpose invalidates the older unused ones (used_at is set on them). Reset: 60 minutes, verify: 72 hours.
CREATE TABLE auth_token (
    id           BIGSERIAL    PRIMARY KEY,
    user_id      BIGINT       NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
    purpose      VARCHAR(20)  NOT NULL CHECK (purpose IN ('PASSWORD_RESET', 'EMAIL_VERIFY')),
    token_hash   CHAR(64)     NOT NULL UNIQUE,
    expires_at   TIMESTAMPTZ  NOT NULL,
    used_at      TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    requested_ip VARCHAR(45)
);
CREATE INDEX ix_auth_token_open ON auth_token (user_id, purpose) WHERE used_at IS NULL;
CREATE INDEX ix_auth_token_expiry ON auth_token (expires_at);

-- ---------------------------------------------------------------- email verification
-- NULL = not verified. Existing accounts are verified now (nobody is nagged); new accounts start unverified.
ALTER TABLE users ADD COLUMN email_verified_at TIMESTAMPTZ;
UPDATE users SET email_verified_at = now();

-- ---------------------------------------------------------------- admin-editable templates
-- No row = the built-in file template (today's behaviour). html_body is the content block (wrapped in the shared layout),
-- text_body is the plain-text body without the "Subject:" line.
CREATE TABLE email_template (
    template_key VARCHAR(60)  PRIMARY KEY,
    subject      VARCHAR(300) NOT NULL,
    html_body    TEXT         NOT NULL,
    text_body    TEXT         NOT NULL,
    updated_by   BIGINT       REFERENCES users (user_id),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version      INT          NOT NULL DEFAULT 1
);

-- Every save and every reset of a template. action RESET keeps the content that was removed.
CREATE TABLE email_template_history (
    id           BIGSERIAL    PRIMARY KEY,
    template_key VARCHAR(60)  NOT NULL,
    version      INT          NOT NULL,
    action       VARCHAR(10)  NOT NULL CHECK (action IN ('SAVED', 'RESET')),
    subject      VARCHAR(300) NOT NULL,
    html_body    TEXT         NOT NULL,
    text_body    TEXT         NOT NULL,
    changed_by   BIGINT       REFERENCES users (user_id),
    changed_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_email_template_history_key ON email_template_history (template_key, id);

-- ---------------------------------------------------------------- notification preferences
-- Only the non-critical categories can be switched off. No row = enabled.
CREATE TABLE notification_preference (
    user_id    BIGINT       NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
    category   VARCHAR(30)  NOT NULL CHECK (category IN ('QUIZ_ASSIGNED', 'QUIZ_SCHEDULED', 'EXAM_REMINDER', 'EXAM_CANCELLED', 'ATTEMPT_RECEIPT')),
    enabled    BOOLEAN      NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, category)
);

-- ---------------------------------------------------------------- exam reminders
-- One row when the reminders of one offset for one exam start time were queued: the 5-minute job skips the quiz afterwards.
-- starts_at is part of the key, so a rescheduled exam gets its reminders again.
CREATE TABLE exam_reminder_run (
    quiz_id    BIGINT       NOT NULL REFERENCES quizzes (quiz_id) ON DELETE CASCADE,
    reminder   VARCHAR(30)  NOT NULL,
    starts_at  TIMESTAMPTZ  NOT NULL,
    queued     INT          NOT NULL DEFAULT 0,
    ran_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (quiz_id, reminder, starts_at)
);

-- ---------------------------------------------------------------- contact form
CREATE TABLE contact_message (
    id                BIGSERIAL     PRIMARY KEY,
    name              VARCHAR(200)  NOT NULL,
    email             VARCHAR(255)  NOT NULL,
    subject           VARCHAR(200)  NOT NULL,
    message           VARCHAR(5000) NOT NULL,
    status            VARCHAR(10)   NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW', 'READ', 'ARCHIVED')),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    ip                VARCHAR(45),
    status_changed_by BIGINT        REFERENCES users (user_id),
    status_changed_at TIMESTAMPTZ
);
CREATE INDEX ix_contact_message_status ON contact_message (status, id);

-- ---------------------------------------------------------------- platform settings
CREATE TABLE platform_setting (
    setting_key   VARCHAR(60)  PRIMARY KEY,
    setting_value VARCHAR(500) NOT NULL,
    updated_by    BIGINT       REFERENCES users (user_id),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

INSERT INTO platform_setting (setting_key, setting_value) VALUES
    ('requireVerifiedEmailToAttempt', 'false'),
    ('examReminderOffsets', 'PT24H,PT1H'),
    ('contactFormEnabled', 'true');
