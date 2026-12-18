-- Quiz Master schema v11: quiz assignment (college quizzes assigned to departments or students).
-- Phase 6 piece 6c (workload 20261218-0009). Never edit this file after it has been applied.

CREATE TABLE quiz_assignment (
    id              BIGSERIAL   PRIMARY KEY,
    quiz_id         BIGINT      NOT NULL REFERENCES quizzes (quiz_id) ON DELETE CASCADE,
    organisation_id BIGINT      NOT NULL REFERENCES organisation (id),
    department_id   BIGINT      REFERENCES department (id) ON DELETE CASCADE,
    user_id         BIGINT      REFERENCES users (user_id) ON DELETE CASCADE,
    assigned_by     BIGINT      REFERENCES users (user_id) ON DELETE SET NULL,
    assigned_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- exactly one target: a department or a single student
    CONSTRAINT ck_quiz_assignment_one_target CHECK ((department_id IS NULL) <> (user_id IS NULL))
);

-- one assignment per target and quiz
CREATE UNIQUE INDEX ux_quiz_assignment_department ON quiz_assignment (quiz_id, department_id) WHERE department_id IS NOT NULL;
CREATE UNIQUE INDEX ux_quiz_assignment_user ON quiz_assignment (quiz_id, user_id) WHERE user_id IS NOT NULL;
-- "which quizzes are assigned to me / my department" (student exam list)
CREATE INDEX idx_quiz_assignment_department ON quiz_assignment (department_id, quiz_id) WHERE department_id IS NOT NULL;
CREATE INDEX idx_quiz_assignment_user ON quiz_assignment (user_id, quiz_id) WHERE user_id IS NOT NULL;
CREATE INDEX idx_quiz_assignment_org ON quiz_assignment (organisation_id, id);

-- attempts used by one student on one quiz (max_attempts check and the exam list)
CREATE INDEX idx_quiz_results_user_quiz ON quiz_results (user_id, quiz_quiz_id);
-- exam window filters of the student list
CREATE INDEX idx_quizzes_window ON quizzes (starts_at, ends_at) WHERE status = 'PUBLISHED';
