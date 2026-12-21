-- Quiz Master schema v2: identity, organisations (colleges), departments, memberships, audit log.
-- Phase 3 (workload 20261218-0005). Never edit this file after it has been applied.

ALTER TABLE users
    ADD COLUMN email VARCHAR(255),
    ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT now();

-- NULL email only for accounts created before V2; the API requires an email for every new account.
CREATE UNIQUE INDEX ux_users_email ON users (lower(email)) WHERE email IS NOT NULL;

CREATE TABLE organisation (
    id             BIGSERIAL    PRIMARY KEY,
    type           VARCHAR(20)  NOT NULL CHECK (type IN ('COLLEGE', 'INDIVIDUAL')),
    name           VARCHAR(200) NOT NULL,
    slug           VARCHAR(120) NOT NULL UNIQUE,
    status         VARCHAR(20)  NOT NULL CHECK (status IN ('APPLIED', 'ACTIVE', 'REJECTED', 'SUSPENDED')),
    contact_email  VARCHAR(255),
    contact_phone  VARCHAR(20),
    address        VARCHAR(500),
    status_reason  VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_at     TIMESTAMPTZ,
    decided_by     BIGINT REFERENCES users (user_id)
);
CREATE INDEX idx_organisation_status ON organisation (status, id);

CREATE TABLE department (
    id              BIGSERIAL    PRIMARY KEY,
    organisation_id BIGINT       NOT NULL REFERENCES organisation (id),
    name            VARCHAR(150) NOT NULL,
    join_code       VARCHAR(12)  NOT NULL UNIQUE,
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (organisation_id, name)
);

CREATE TABLE membership (
    id              BIGSERIAL   PRIMARY KEY,
    user_id         BIGINT      NOT NULL REFERENCES users (user_id),
    organisation_id BIGINT      NOT NULL REFERENCES organisation (id),
    role            VARCHAR(20) NOT NULL CHECK (role IN ('COLLEGE_ADMIN', 'TEACHER', 'STUDENT', 'CREATOR')),
    status          VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'ACTIVE', 'REJECTED', 'SUSPENDED')),
    registration_no VARCHAR(50),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_at      TIMESTAMPTZ,
    decided_by      BIGINT REFERENCES users (user_id),
    UNIQUE (user_id, organisation_id, role)
);
CREATE UNIQUE INDEX ux_membership_reg_no ON membership (organisation_id, lower(registration_no))
    WHERE registration_no IS NOT NULL;
CREATE INDEX idx_membership_org_role_status ON membership (organisation_id, role, status, id);
CREATE INDEX idx_membership_user ON membership (user_id);

CREATE TABLE membership_department (
    membership_id BIGINT NOT NULL REFERENCES membership (id) ON DELETE CASCADE,
    department_id BIGINT NOT NULL REFERENCES department (id),
    PRIMARY KEY (membership_id, department_id)
);
CREATE INDEX idx_membership_department_dept ON membership_department (department_id);

CREATE TABLE audit_log (
    id              BIGSERIAL    PRIMARY KEY,
    at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    actor_user_id   BIGINT REFERENCES users (user_id),
    organisation_id BIGINT REFERENCES organisation (id),
    action          VARCHAR(60)  NOT NULL,
    target_type     VARCHAR(40),
    target_id       BIGINT,
    details         VARCHAR(1000)
);
CREATE INDEX idx_audit_log_org ON audit_log (organisation_id, id);
