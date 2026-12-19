-- Quiz Master schema v13: the examination engine (attempts, saved answers, integrity events, results publishing).
-- Phase 8 piece 8b (workload 20261219-0011). Never edit this file after it has been applied.
-- Every legacy quiz_results row becomes one PUBLISHED attempt (linked by legacy_result_id); quiz_results stays untouched.

-- ---------------------------------------------------------------- quiz setting
-- true: results of objective-only quizzes also wait until the owner publishes them (default = today's behaviour: shown at once)
ALTER TABLE quizzes ADD COLUMN hold_results BOOLEAN NOT NULL DEFAULT FALSE;

-- ---------------------------------------------------------------- attempts
-- One try of one student at one quiz. question_snapshot freezes the questions (text, options with correct flags, accepted
-- answers, marks) when the attempt starts, so later edits of the bank never change a result. All times are server times.
CREATE TABLE quiz_attempt (
    id                 BIGSERIAL     PRIMARY KEY,
    quiz_id            BIGINT        NOT NULL REFERENCES quizzes (quiz_id),
    user_id            BIGINT        NOT NULL REFERENCES users (user_id),
    organisation_id    BIGINT        NOT NULL REFERENCES organisation (id),
    attempt_no         INT           NOT NULL CHECK (attempt_no >= 1),
    status             VARCHAR(20)   NOT NULL CHECK (status IN ('IN_PROGRESS', 'SUBMITTED', 'EVALUATED', 'PUBLISHED')),
    started_at         TIMESTAMPTZ   NOT NULL,
    deadline_at        TIMESTAMPTZ   NOT NULL,
    submitted_at       TIMESTAMPTZ,
    submit_reason      VARCHAR(20)   CHECK (submit_reason IN ('MANUAL', 'TIME_UP', 'AUTO_SERVER')),
    evaluated_at       TIMESTAMPTZ,
    published_at       TIMESTAMPTZ,
    published_by       BIGINT        REFERENCES users (user_id),
    question_order     JSONB         NOT NULL DEFAULT '[]'::jsonb,
    option_order       JSONB         NOT NULL DEFAULT '{}'::jsonb,
    question_snapshot  JSONB         NOT NULL,
    score              NUMERIC(10, 2),
    max_score          NUMERIC(10, 2),
    correct_count      INT,
    incorrect_count    INT,
    attempted_count    INT,
    unattempted_count  INT,
    pending_count      INT,
    time_taken_seconds INT,
    passed             BOOLEAN,
    event_count        INT           NOT NULL DEFAULT 0,
    integrity_count    INT           NOT NULL DEFAULT 0,
    legacy_result_id   BIGINT        REFERENCES quiz_results (quiz_res_id) ON DELETE SET NULL,
    version            BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_quiz_attempt_deadline CHECK (deadline_at >= started_at),
    CONSTRAINT ck_quiz_attempt_submitted CHECK ((status = 'IN_PROGRESS') = (submitted_at IS NULL))
);

CREATE UNIQUE INDEX ux_quiz_attempt_number ON quiz_attempt (quiz_id, user_id, attempt_no);
-- at most one running attempt per student and quiz (two quick "start" clicks cannot create two)
CREATE UNIQUE INDEX ux_quiz_attempt_one_running ON quiz_attempt (quiz_id, user_id) WHERE status = 'IN_PROGRESS';
CREATE UNIQUE INDEX ux_quiz_attempt_legacy ON quiz_attempt (legacy_result_id) WHERE legacy_result_id IS NOT NULL;
-- "my attempts" (newest first) and the attempt count of one student over a page of quizzes
CREATE INDEX idx_quiz_attempt_user ON quiz_attempt (user_id, id DESC);
CREATE INDEX idx_quiz_attempt_user_quiz ON quiz_attempt (user_id, quiz_id);
-- staff lists of one quiz: all, by status
CREATE INDEX idx_quiz_attempt_quiz ON quiz_attempt (quiz_id, id DESC);
CREATE INDEX idx_quiz_attempt_quiz_status ON quiz_attempt (quiz_id, status, id DESC);
CREATE INDEX idx_quiz_attempt_org ON quiz_attempt (organisation_id, id);
-- the auto-submit job: running attempts by deadline
CREATE INDEX idx_quiz_attempt_deadline ON quiz_attempt (deadline_at) WHERE status = 'IN_PROGRESS';

-- ---------------------------------------------------------------- answers
-- question_id has no foreign key on purpose: the attempt keeps working from its snapshot whatever happens to the bank.
CREATE TABLE attempt_answer (
    id                 BIGSERIAL     PRIMARY KEY,
    attempt_id         BIGINT        NOT NULL REFERENCES quiz_attempt (id) ON DELETE CASCADE,
    question_id        BIGINT        NOT NULL,
    selected_option_ids JSONB        NOT NULL DEFAULT '[]'::jsonb,
    text_answer        TEXT          CHECK (char_length(text_answer) <= 10000),
    marked_for_review  BOOLEAN       NOT NULL DEFAULT FALSE,
    visited            BOOLEAN       NOT NULL DEFAULT FALSE,
    answered_at        TIMESTAMPTZ,
    auto_marks         NUMERIC(8, 2),
    awarded_marks      NUMERIC(8, 2) CHECK (awarded_marks >= 0),
    evaluator_comment  VARCHAR(2000),
    evaluated_by       BIGINT        REFERENCES users (user_id),
    evaluated_at       TIMESTAMPTZ,
    is_correct         BOOLEAN,
    CONSTRAINT uq_attempt_answer UNIQUE (attempt_id, question_id)
);

-- ---------------------------------------------------------------- integrity events (at most 500 rows per attempt; more are only counted)
CREATE TABLE attempt_event (
    id          BIGSERIAL    PRIMARY KEY,
    attempt_id  BIGINT       NOT NULL REFERENCES quiz_attempt (id) ON DELETE CASCADE,
    type        VARCHAR(30)  NOT NULL CHECK (type IN ('TAB_HIDDEN', 'TAB_VISIBLE', 'FULLSCREEN_EXIT', 'FULLSCREEN_ENTER',
                'COPY_BLOCKED', 'PASTE_BLOCKED', 'CUT_BLOCKED', 'CONTEXT_MENU_BLOCKED', 'PRINT_SCREEN', 'PRINT_BLOCKED',
                'LEAVE_PAGE', 'RESUMED', 'BLUR')),
    occurred_at TIMESTAMPTZ  NOT NULL,
    details     VARCHAR(500)
);
CREATE INDEX idx_attempt_event_attempt ON attempt_event (attempt_id, id);

-- ---------------------------------------------------------------- data move: legacy results become published attempts
-- score = the old total, max_score = the quiz's marks over its ACTIVE questions today, counts unknown (NULL), nothing to
-- review (empty snapshot). attempt_no follows the order of the old result ids per student and quiz.
INSERT INTO quiz_attempt (quiz_id, user_id, organisation_id, attempt_no, status, started_at, deadline_at, submitted_at,
                          submit_reason, evaluated_at, published_at, question_snapshot, score, max_score, passed, legacy_result_id)
SELECT r.quiz_quiz_id, r.user_id, q.owner_organisation_id,
       row_number() OVER (PARTITION BY r.quiz_quiz_id, r.user_id ORDER BY r.quiz_res_id),
       'PUBLISHED', COALESCE(r.attempted_at, now()), COALESCE(r.attempted_at, now()), COALESCE(r.attempted_at, now()),
       'MANUAL', COALESCE(r.attempted_at, now()), COALESCE(r.attempted_at, now()),
       jsonb_build_object('negativeMarking', q.negative_marking, 'passMarks', q.pass_marks, 'questions', '[]'::jsonb),
       round(r.total_obtained_marks::numeric, 2),
       COALESCE(m.total, 0),
       CASE WHEN q.pass_marks IS NULL THEN NULL ELSE round(r.total_obtained_marks::numeric, 2) >= q.pass_marks END,
       r.quiz_res_id
FROM quiz_results r
JOIN quizzes q ON q.quiz_id = r.quiz_quiz_id
LEFT JOIN (SELECT qq.quiz_id, sum(COALESCE(qq.marks_override, x.marks)) AS total
           FROM quiz_question qq JOIN questions x ON x.ques_id = qq.question_id
           WHERE x.status = 'ACTIVE' GROUP BY qq.quiz_id) m ON m.quiz_id = r.quiz_quiz_id;
