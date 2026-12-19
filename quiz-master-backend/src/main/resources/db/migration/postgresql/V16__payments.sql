-- Quiz Master schema v16: payments and monetisation.
-- Phase 11 (workload 20261219-0014). Never edit this file after it has been applied.
-- Adds: payments (per-quiz purchases), webhook events (idempotency), refunds, creator earnings, commission settings (platform
-- default + per-creator override), Stripe Connect payout accounts and settlements. Money is always whole paise (BIGINT), currency INR.
-- Nothing that exists today changes behaviour: quizzes keep their price_paise, free quizzes stay free.

-- ---------------------------------------------------------------- payment
-- status: CREATED -> PENDING -> PAID | FAILED | CANCELLED; PAID -> PARTIALLY_REFUNDED -> REFUNDED (or PAID -> REFUNDED).
-- seller_user_id NULL = the quiz belongs to the platform (commission is 100 %). commission_rate is frozen on the payment.
-- refunded_paise is the sum of PROCESSED refunds; the CHECK keeps it from ever passing the amount paid.
CREATE TABLE payment (
    id                        BIGSERIAL    PRIMARY KEY,
    public_ref                VARCHAR(20)  NOT NULL UNIQUE,
    user_id                   BIGINT       NOT NULL REFERENCES users (user_id),
    quiz_id                   BIGINT       NOT NULL REFERENCES quizzes (quiz_id),
    seller_user_id            BIGINT       REFERENCES users (user_id),
    amount_paise              BIGINT       NOT NULL CHECK (amount_paise > 0),
    currency                  VARCHAR(3)   NOT NULL DEFAULT 'INR',
    gateway                   VARCHAR(10)  NOT NULL CHECK (gateway IN ('STRIPE', 'DEMO')),
    status                    VARCHAR(20)  NOT NULL CHECK (status IN
                              ('CREATED', 'PENDING', 'PAID', 'FAILED', 'CANCELLED', 'PARTIALLY_REFUNDED', 'REFUNDED')),
    gateway_session_id        VARCHAR(255),
    gateway_payment_intent_id VARCHAR(255) UNIQUE,
    checkout_url              TEXT,
    destination_account_id    VARCHAR(64),
    commission_rate           NUMERIC(5,2) NOT NULL CHECK (commission_rate >= 0 AND commission_rate <= 100),
    commission_paise          BIGINT       NOT NULL CHECK (commission_paise >= 0),
    seller_amount_paise       BIGINT       NOT NULL CHECK (seller_amount_paise >= 0),
    refunded_paise            BIGINT       NOT NULL DEFAULT 0,
    idempotency_key           VARCHAR(80)  NOT NULL UNIQUE,
    created_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    paid_at                   TIMESTAMPTZ,
    failure_reason            VARCHAR(500),
    CHECK (commission_paise + seller_amount_paise = amount_paise),
    CHECK (refunded_paise >= 0 AND refunded_paise <= amount_paise)
);
-- One entitlement per person and quiz; one open checkout per person and quiz (it is reused).
CREATE UNIQUE INDEX ux_payment_entitlement ON payment (user_id, quiz_id) WHERE status IN ('PAID', 'PARTIALLY_REFUNDED');
CREATE UNIQUE INDEX ux_payment_open ON payment (user_id, quiz_id) WHERE status IN ('CREATED', 'PENDING');
CREATE INDEX ix_payment_user ON payment (user_id, id DESC);
CREATE INDEX ix_payment_seller ON payment (seller_user_id, id DESC);
CREATE INDEX ix_payment_status ON payment (status, id DESC);
CREATE INDEX ix_payment_created ON payment (created_at);
CREATE INDEX ix_payment_paid ON payment (paid_at);
CREATE INDEX ix_payment_session ON payment (gateway_session_id);
CREATE INDEX ix_payment_quiz ON payment (quiz_id);

-- ---------------------------------------------------------------- payment_event (webhook idempotency)
-- One row per gateway event ever processed; only a hash of the payload is kept (never the payload).
CREATE TABLE payment_event (
    id               BIGSERIAL    PRIMARY KEY,
    payment_id       BIGINT       REFERENCES payment (id),
    gateway_event_id VARCHAR(100) NOT NULL UNIQUE,
    type             VARCHAR(80)  NOT NULL,
    payload_hash     VARCHAR(64)  NOT NULL,
    received_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_payment_event_payment ON payment_event (payment_id);

-- ---------------------------------------------------------------- refund
-- REQUESTED -> APPROVED -> PROCESSED | FAILED; REQUESTED -> REJECTED. origin: REQUEST (student asked), ADMIN (direct refund),
-- GATEWAY (a refund made in the Stripe dashboard that we learned about from a webhook).
CREATE TABLE refund (
    id                     BIGSERIAL    PRIMARY KEY,
    payment_id             BIGINT       NOT NULL REFERENCES payment (id),
    amount_paise           BIGINT       NOT NULL CHECK (amount_paise > 0),
    reason                 VARCHAR(1000),
    status                 VARCHAR(12)  NOT NULL CHECK (status IN ('REQUESTED', 'APPROVED', 'PROCESSED', 'FAILED', 'REJECTED')),
    origin                 VARCHAR(10)  NOT NULL DEFAULT 'REQUEST' CHECK (origin IN ('REQUEST', 'ADMIN', 'GATEWAY')),
    requested_by           BIGINT       REFERENCES users (user_id),
    decided_by             BIGINT       REFERENCES users (user_id),
    decision_note          VARCHAR(1000),
    override_after_attempt BOOLEAN      NOT NULL DEFAULT FALSE,
    gateway_refund_id      VARCHAR(255) UNIQUE,
    failure_reason         VARCHAR(500),
    requested_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_at             TIMESTAMPTZ,
    processed_at           TIMESTAMPTZ
);
CREATE INDEX ix_refund_payment ON refund (payment_id);
CREATE INDEX ix_refund_status ON refund (status, id DESC);
CREATE INDEX ix_refund_requested_by ON refund (requested_by, id DESC);
-- A payment has at most one refund request waiting for the admin.
CREATE UNIQUE INDEX ux_refund_open_request ON refund (payment_id) WHERE status = 'REQUESTED';

-- ---------------------------------------------------------------- creator_earning
-- One row per paid sale of a creator's quiz. net_paise is the creator's share at the time of sale; refunded_paise is the part of it
-- taken back by refunds. HELD: the creator had no payout account ready, so the money waits on the platform.
CREATE TABLE creator_earning (
    id              BIGSERIAL    PRIMARY KEY,
    payment_id      BIGINT       NOT NULL UNIQUE REFERENCES payment (id),
    seller_user_id  BIGINT       NOT NULL REFERENCES users (user_id),
    gross_paise     BIGINT       NOT NULL CHECK (gross_paise > 0),
    commission_paise BIGINT      NOT NULL CHECK (commission_paise >= 0),
    net_paise       BIGINT       NOT NULL CHECK (net_paise >= 0),
    refunded_paise  BIGINT       NOT NULL DEFAULT 0,
    status          VARCHAR(12)  NOT NULL CHECK (status IN ('HELD', 'PENDING', 'AVAILABLE', 'PAID_OUT', 'REVERSED')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (refunded_paise >= 0 AND refunded_paise <= net_paise)
);
CREATE INDEX ix_creator_earning_seller ON creator_earning (seller_user_id, id DESC);
CREATE INDEX ix_creator_earning_status ON creator_earning (seller_user_id, status);

-- ---------------------------------------------------------------- commission_config
-- seller_user_id NULL = the platform default (exactly one row, seeded at 20.00 %); a row with a creator is that creator's override.
CREATE TABLE commission_config (
    id             BIGSERIAL    PRIMARY KEY,
    seller_user_id BIGINT       UNIQUE REFERENCES users (user_id),
    rate           NUMERIC(5,2) NOT NULL CHECK (rate >= 0 AND rate <= 100),
    updated_by     BIGINT       REFERENCES users (user_id),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_commission_default ON commission_config ((seller_user_id IS NULL)) WHERE seller_user_id IS NULL;
INSERT INTO commission_config (seller_user_id, rate) VALUES (NULL, 20.00);

-- ---------------------------------------------------------------- payout_account (Stripe Connect Express)
CREATE TABLE payout_account (
    seller_user_id    BIGINT       PRIMARY KEY REFERENCES users (user_id),
    gateway           VARCHAR(10)  NOT NULL CHECK (gateway IN ('STRIPE', 'DEMO')),
    stripe_account_id VARCHAR(64)  NOT NULL,
    charges_enabled   BOOLEAN      NOT NULL DEFAULT FALSE,
    payouts_enabled   BOOLEAN      NOT NULL DEFAULT FALSE,
    details_submitted BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_payout_account_stripe ON payout_account (stripe_account_id);

-- ---------------------------------------------------------------- settlement
-- Money moved (or, in DEMO, pretended to move) to a creator. reference is the gateway transfer id (or "demo-..."); unique so a
-- transfer event delivered twice records once.
CREATE TABLE settlement (
    id             BIGSERIAL    PRIMARY KEY,
    seller_user_id BIGINT       NOT NULL REFERENCES users (user_id),
    payment_id     BIGINT       REFERENCES payment (id),
    amount_paise   BIGINT       NOT NULL CHECK (amount_paise > 0),
    gateway        VARCHAR(10)  NOT NULL CHECK (gateway IN ('STRIPE', 'DEMO')),
    reference      VARCHAR(100) NOT NULL UNIQUE,
    status         VARCHAR(12)  NOT NULL CHECK (status IN ('PAID', 'SIMULATED', 'REVERSED')),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_settlement_seller ON settlement (seller_user_id, id DESC);
CREATE INDEX ix_settlement_created ON settlement (created_at);

-- ---------------------------------------------------------------- email: payment receipt attachment
ALTER TABLE email_attachment DROP CONSTRAINT IF EXISTS email_attachment_kind_check;
ALTER TABLE email_attachment ADD CONSTRAINT email_attachment_kind_check
    CHECK (kind IN ('RESULT_CARD', 'CERTIFICATE', 'PAYMENT_RECEIPT'));

-- ---------------------------------------------------------------- existing data
-- A college cannot sell quizzes (price is forced to 0 when it is saved). Older college quizzes that still carry a price are reported,
-- not changed (migration_issue kind COLLEGE_QUIZ_PRICED); they cannot be bought.
INSERT INTO migration_issue (kind, ref_type, ref_id, detail)
SELECT 'COLLEGE_QUIZ_PRICED', 'QUIZ', q.quiz_id,
       'College quiz has price_paise=' || q.price_paise || '; colleges cannot sell quizzes, so it cannot be bought (price left unchanged)'
FROM quizzes q JOIN organisation o ON o.id = q.owner_organisation_id
WHERE o.type = 'COLLEGE' AND q.price_paise > 0;
