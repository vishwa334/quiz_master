-- Quiz Master schema v4: email outbox (queue), attempt log and dev mailbox.
-- Phase 4 piece 4b-2 (workload 20261218-0007). Never edit this file after it has been applied.

CREATE TABLE email_outbox (
    id                  BIGSERIAL    PRIMARY KEY,
    organisation_id     BIGINT REFERENCES organisation (id),
    template            VARCHAR(60)  NOT NULL,
    to_address          VARCHAR(255) NOT NULL,
    to_name             VARCHAR(200),
    subject             VARCHAR(300) NOT NULL,
    body_text           TEXT         NOT NULL,
    body_html           TEXT         NOT NULL,
    status              VARCHAR(20)  NOT NULL
                        CHECK (status IN ('QUEUED', 'SENDING', 'RETRYING', 'SENT', 'FAILED', 'CANCELLED')),
    attempts            INT          NOT NULL DEFAULT 0,
    next_attempt_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    claimed_at          TIMESTAMPTZ,
    last_error          VARCHAR(500),
    provider_used       VARCHAR(20),
    provider_message_id VARCHAR(200),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at             TIMESTAMPTZ,
    created_by          BIGINT REFERENCES users (user_id),
    dedupe_key          VARCHAR(200) UNIQUE
);

-- The dispatcher looks for due rows: (status, next_attempt_at).
CREATE INDEX ix_email_outbox_due ON email_outbox (status, next_attempt_at);
CREATE INDEX ix_email_outbox_org ON email_outbox (organisation_id, id);

CREATE TABLE email_attempt (
    id          BIGSERIAL    PRIMARY KEY,
    outbox_id   BIGINT       NOT NULL REFERENCES email_outbox (id) ON DELETE CASCADE,
    attempt_no  INT          NOT NULL,
    provider    VARCHAR(20)  NOT NULL,
    started_at  TIMESTAMPTZ  NOT NULL,
    finished_at TIMESTAMPTZ  NOT NULL,
    outcome     VARCHAR(20)  NOT NULL CHECK (outcome IN ('SUCCESS', 'RETRYABLE', 'PERMANENT')),
    error       VARCHAR(500)
);

CREATE INDEX ix_email_attempt_outbox ON email_attempt (outbox_id, attempt_no);
-- Daily cap per provider counts successful attempts since midnight.
CREATE INDEX ix_email_attempt_provider_day ON email_attempt (provider, started_at);

-- DEV provider: the rendered email is stored here instead of being sent.
CREATE TABLE dev_mailbox (
    id           BIGSERIAL    PRIMARY KEY,
    outbox_id    BIGINT,
    to_address   VARCHAR(255) NOT NULL,
    to_name      VARCHAR(200),
    from_address VARCHAR(255) NOT NULL,
    subject      VARCHAR(300) NOT NULL,
    body_text    TEXT         NOT NULL,
    body_html    TEXT         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
