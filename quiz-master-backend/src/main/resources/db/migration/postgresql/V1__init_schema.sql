-- Quiz Master schema v1 (PostgreSQL). Matches the JPA entities as of workload 20261218-0004.
-- Never edit this file after it has been applied; add V2__..., V3__... instead.

CREATE TABLE roles (
    role_name        VARCHAR(50)  PRIMARY KEY,
    role_description VARCHAR(255)
);

CREATE TABLE users (
    user_id      BIGSERIAL    PRIMARY KEY,
    first_name   VARCHAR(100),
    last_name    VARCHAR(100),
    username     VARCHAR(100) NOT NULL UNIQUE,
    password     VARCHAR(255) NOT NULL,
    phone_number VARCHAR(20),
    is_active    BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE user_role (
    user_id BIGINT      NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
    role_id VARCHAR(50) NOT NULL REFERENCES roles (role_name),
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE categories (
    cat_id      BIGSERIAL    PRIMARY KEY,
    title       VARCHAR(255) NOT NULL,
    description VARCHAR(255)
);

CREATE TABLE quizzes (
    quiz_id          BIGSERIAL     PRIMARY KEY,
    title            VARCHAR(255)  NOT NULL,
    description      VARCHAR(5000),
    is_active        BOOLEAN       NOT NULL DEFAULT FALSE,
    category_cat_id  BIGINT        REFERENCES categories (cat_id)
);
CREATE INDEX idx_quizzes_category ON quizzes (category_cat_id);

CREATE TABLE questions (
    ques_id      BIGSERIAL     PRIMARY KEY,
    question     VARCHAR(5000) NOT NULL,
    image        VARCHAR(255),
    option1      VARCHAR(255),
    option2      VARCHAR(255),
    option3      VARCHAR(255),
    option4      VARCHAR(255),
    answer       VARCHAR(255)  NOT NULL,
    quiz_quiz_id BIGINT        REFERENCES quizzes (quiz_id) ON DELETE CASCADE
);
CREATE INDEX idx_questions_quiz ON questions (quiz_quiz_id);

CREATE TABLE quiz_results (
    quiz_res_id          BIGSERIAL   PRIMARY KEY,
    user_id              BIGINT      NOT NULL REFERENCES users (user_id),
    total_obtained_marks REAL        NOT NULL,
    attempt_datetime     VARCHAR(255),
    quiz_quiz_id         BIGINT      NOT NULL REFERENCES quizzes (quiz_id)
);
CREATE INDEX idx_quiz_results_user ON quiz_results (user_id, quiz_res_id);
CREATE INDEX idx_quiz_results_quiz ON quiz_results (quiz_quiz_id);

INSERT INTO roles (role_name, role_description) VALUES
    ('USER',  'Default Role provided to each user'),
    ('ADMIN', 'Superuser, who has access for all functionality');
