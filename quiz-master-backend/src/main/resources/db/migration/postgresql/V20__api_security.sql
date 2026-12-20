-- Quiz Master schema v20: storage of the API security layer qm-sec/1 (device keys, replay protection, idempotency, security audit).
-- Phase 16.2 (workload 20261220-0007). Never edit this file after it has been applied.
-- Source: docs/security/16.1-PROTOCOL-SPEC.md (sections 9.4 to 9.8, 10.3, 11.2, 15). The tables stay empty and unused while
-- security.api.enabled is false (the default); switching the layer off needs no data migration. Nothing that exists today changes.
-- No column can hold a private key: only public keys (SPKI DER), hashes of secrets and audit facts are stored.

-- ---------------------------------------------------------------- client_devices
-- One row per browser/device a person registered. Created together with its first (PENDING) key set; the label is shown to the person.
CREATE TABLE client_devices (
    id         UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    BIGINT       NOT NULL REFERENCES users (user_id),
    label      VARCHAR(60)  NOT NULL CHECK (char_length(label) BETWEEN 1 AND 60),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
-- cursor paging of "my devices", newest first: (created_at, id)
CREATE INDEX ix_client_devices_user ON client_devices (user_id, created_at DESC, id DESC);

-- ---------------------------------------------------------------- client_public_keys
-- A key set is one signing key and one encryption key of a device with the same key_set_no and the same status.
-- status (spec 9.6): PENDING -> ACTIVE -> RETIRING -> EXPIRED; PENDING|ACTIVE|RETIRING -> REVOKED; PENDING -> EXPIRED. EXPIRED and REVOKED are final.
-- key_id is "dev-sig-" or "dev-enc-" plus base64url of the first 16 bytes of SHA-256(public_key); the server recomputes it at registration.
CREATE TABLE client_public_keys (
    id           BIGSERIAL    PRIMARY KEY,
    user_id      BIGINT       NOT NULL REFERENCES users (user_id),
    device_id    UUID         NOT NULL REFERENCES client_devices (id),
    key_set_no   INT          NOT NULL CHECK (key_set_no >= 1),
    key_id       VARCHAR(64)  NOT NULL UNIQUE CHECK (key_id ~ '^[A-Za-z0-9_-]{1,64}$'),
    key_type     VARCHAR(3)   NOT NULL CHECK (key_type IN ('ENC', 'SIG')),
    public_key   BYTEA        NOT NULL,
    algorithm    VARCHAR(20)  NOT NULL,
    modulus_bits INT          NOT NULL CHECK (modulus_bits = 3072),
    status       VARCHAR(10)  NOT NULL CHECK (status IN ('PENDING', 'ACTIVE', 'RETIRING', 'EXPIRED', 'REVOKED')),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    activated_at TIMESTAMPTZ,
    expires_at   TIMESTAMPTZ,
    revoked_at   TIMESTAMPTZ,
    revoked_by   VARCHAR(30)  CHECK (revoked_by IN ('USER', 'LOGOUT', 'ADMIN', 'SYSTEM_PASSWORD_CHANGE', 'SYSTEM_ACCOUNT_DISABLED', 'SUPERSEDED', 'ACTIVATION_FAILED')),
    last_used_at TIMESTAMPTZ,
    CHECK ((key_type = 'SIG' AND algorithm = 'PS256') OR (key_type = 'ENC' AND algorithm = 'RSA-OAEP-256')),
    CHECK ((status = 'REVOKED') = (revoked_at IS NOT NULL AND revoked_by IS NOT NULL)),
    CHECK (status NOT IN ('ACTIVE', 'RETIRING') OR activated_at IS NOT NULL),
    UNIQUE (device_id, key_set_no, key_type)
);
-- At most one ACTIVE and at most one PENDING key of each type per device. (The sketch in spec 9.8 names one index over both states, but a rotation
-- registers the next key set as PENDING while the current one is still ACTIVE, so the two states get one partial unique index each.)
CREATE UNIQUE INDEX ux_client_keys_active ON client_public_keys (device_id, key_type) WHERE status = 'ACTIVE';
CREATE UNIQUE INDEX ux_client_keys_pending ON client_public_keys (device_id, key_type) WHERE status = 'PENDING';
CREATE INDEX ix_client_keys_device ON client_public_keys (device_id, key_set_no DESC);
CREATE INDEX ix_client_keys_user_status ON client_public_keys (user_id, status);
-- clean-up job: PENDING past 300 s, ACTIVE past expires_at, RETIRING past the grace
CREATE INDEX ix_client_keys_expiry ON client_public_keys (expires_at) WHERE status IN ('PENDING', 'ACTIVE', 'RETIRING');

-- ---------------------------------------------------------------- security_challenges
-- One-time registration or rotation challenge: stored hashed, bound to the user and the purpose, 300 s, single use (spec 9.2 step 1).
CREATE TABLE security_challenges (
    id             UUID         PRIMARY KEY,
    user_id        BIGINT       NOT NULL REFERENCES users (user_id),
    purpose        VARCHAR(8)   NOT NULL CHECK (purpose IN ('REGISTER', 'ROTATE')),
    challenge_hash BYTEA        NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at     TIMESTAMPTZ  NOT NULL,
    used_at        TIMESTAMPTZ
);
-- hourly rate limits (10 challenges per user per hour) and clean-up
CREATE INDEX ix_security_challenges_user ON security_challenges (user_id, created_at DESC);
CREATE INDEX ix_security_challenges_expiry ON security_challenges (expires_at);

-- ---------------------------------------------------------------- security_activation
-- Proof that the device holds the private encryption key (spec 9.2 step 3 and 4): only SHA-256 of the secret is stored; three wrong tries revoke the key set.
CREATE TABLE security_activation (
    device_id   UUID         NOT NULL REFERENCES client_devices (id),
    key_set_no  INT          NOT NULL,
    secret_hash BYTEA        NOT NULL,
    tries       SMALLINT     NOT NULL DEFAULT 0 CHECK (tries BETWEEN 0 AND 3),
    expires_at  TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (device_id, key_set_no)
);

-- ---------------------------------------------------------------- security_download_tickets
-- One-time download ticket for credentials.csv (spec 4.6): only SHA-256 of the ticket, bound to the user and the import, 60 s, consumed once.
CREATE TABLE security_download_tickets (
    ticket_hash BYTEA        PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users (user_id),
    import_id   BIGINT       NOT NULL REFERENCES member_import (id),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at  TIMESTAMPTZ  NOT NULL,
    used_at     TIMESTAMPTZ
);
CREATE INDEX ix_security_tickets_expiry ON security_download_tickets (expires_at);

-- ---------------------------------------------------------------- security_audit_log
-- Append-only facts about key sets, admin setting changes, tickets, idempotency take-overs and (for submit, payment and refund calls) the SHA-256 of the request
-- canonical string with the client key id (spec 9.6 and 15). Never key material, secrets, bodies or tokens. No foreign keys, so the log outlives what it describes.
CREATE TABLE security_audit_log (
    id               BIGSERIAL    PRIMARY KEY,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    event            VARCHAR(60)  NOT NULL,
    actor_user_id    BIGINT,
    user_id          BIGINT,
    device_id        UUID,
    sig_key_id       VARCHAR(64),
    enc_key_id       VARCHAR(64),
    from_state       VARCHAR(10),
    to_state         VARCHAR(10),
    reason           VARCHAR(60),
    canonical_sha256 VARCHAR(43),
    ckid             VARCHAR(64),
    detail           VARCHAR(500)
);
CREATE INDEX ix_security_audit_created ON security_audit_log (created_at DESC, id DESC);
CREATE INDEX ix_security_audit_user ON security_audit_log (user_id, created_at DESC);
CREATE INDEX ix_security_audit_event ON security_audit_log (event, created_at DESC);

-- ---------------------------------------------------------------- api_nonces
-- Replay store (spec 10.3, decision Q6 A: a normal, logged table). The nonce hash is SHA-256("qm-sec/1" LF ckid LF nonce); a row is inserted only AFTER the
-- signature verified: INSERT ... ON CONFLICT (nonce_hash) DO NOTHING, row count 1 = first use, 0 = replay. Rows are removed in batches once expires_at has passed.
CREATE TABLE api_nonces (
    nonce_hash BYTEA        PRIMARY KEY,
    key_id     VARCHAR(64)  NOT NULL,
    expires_at TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_api_nonces_expiry ON api_nonces (expires_at);

-- ---------------------------------------------------------------- api_idempotency
-- Idempotency of retried submits and payments (spec 11.2), per person and key, kept 24 h. body_sha256 is over the plaintext request body; path and query
-- are canonical. State: IN_PROGRESS -> COMPLETED (handler below 500) or deleted (handler 500 or more); IN_PROGRESS -> IN_PROGRESS (take-over after 60 s);
-- COMPLETED -> deleted after 24 h. A stored body is at most 64 KiB (a larger answer stores status and type only, with a NULL body).
CREATE TABLE api_idempotency (
    user_id               BIGINT       NOT NULL REFERENCES users (user_id),
    idem_key              UUID         NOT NULL,
    method                VARCHAR(6)   NOT NULL,
    path                  VARCHAR(2048) NOT NULL,
    query                 TEXT         NOT NULL,
    body_sha256           BYTEA        NOT NULL,
    state                 VARCHAR(12)  NOT NULL CHECK (state IN ('IN_PROGRESS', 'COMPLETED')),
    response_status       SMALLINT,
    response_content_type VARCHAR(200),
    response_body         BYTEA        CHECK (response_body IS NULL OR octet_length(response_body) <= 65536),
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at            TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (user_id, idem_key),
    CHECK (state = 'IN_PROGRESS' OR response_status IS NOT NULL)
);
CREATE INDEX ix_api_idempotency_expiry ON api_idempotency (expires_at);
