-- Quiz Master performance seed (Phase 14d). Builds a large, realistic data set in a SCRATCH schema.
--
--   * It refuses to run unless the current schema name starts with "perf" (never public, never it_test).
--   * It is idempotent: a second run finds the marker table and does nothing. To start over:
--       DROP SCHEMA perf CASCADE; CREATE SCHEMA perf;   -- then start the app once on that schema so Flyway builds the tables
--   * Test-only data: every seeded account has the same documented TEST password (see perf/README.md); nothing real or secret.
--
-- Run (from quiz-master-backend, after the app has created the tables in the perf schema):
--   PGOPTIONS="-c search_path=perf" psql -h localhost -U <user> -d quizmaster -v ON_ERROR_STOP=1 -f perf/seed.sql
--
-- Size: 50 colleges (+1 load-test college), 100 creators, 20,450 users, 2,003 quizzes, ~20k questions, ~200k attempts,
-- ~2M saved answers, 100k emails, 20k payments, 10k learning items, 5k exports, 100k audit rows.
-- Needs: PostgreSQL 13+, no extension.

\set ON_ERROR_STOP on
\timing on

-- ---------------------------------------------------------------- guard
DO $guard$
BEGIN
    IF current_schema() IS NULL OR current_schema() NOT LIKE 'perf%' THEN
        RAISE EXCEPTION 'seed.sql only runs in a scratch schema whose name starts with "perf" (current schema: %). Use PGOPTIONS="-c search_path=perf".', current_schema();
    END IF;
    IF to_regclass('users') IS NULL OR to_regclass('quiz_attempt') IS NULL THEN
        RAISE EXCEPTION 'The tables are missing in schema %: start the app once on this schema so Flyway creates them.', current_schema();
    END IF;
END
$guard$;

SELECT to_regclass('perf_seed_marker') IS NOT NULL AS seeded \gset
\if :seeded
\echo 'Already seeded (perf_seed_marker exists): nothing to do. Drop and recreate the schema to start over.'
\quit
\endif

-- Test-only password for every seeded account: PerfTest-2026!   (BCrypt, cost 10)
\set pwhash '$2a$10$I9k2bSOBnU.to/J1qIrch.z2uFZqC36TYeZz.Wo6C1VSCfga8FjfK'

-- deterministic pseudo-random helper: a non-negative integer from (x, salt)
CREATE FUNCTION pg_temp.h(x bigint, salt int) RETURNS bigint LANGUAGE sql IMMUTABLE AS
$$ SELECT abs(hashint8(x * 31 + salt)::bigint) $$;

SELECT id AS platform_org FROM organisation WHERE type = 'PLATFORM' \gset
SELECT min(u.user_id) AS admin_id FROM users u JOIN user_role r ON r.user_id = u.user_id AND r.role_id = 'ADMIN' \gset

-- ---------------------------------------------------------------- categories: 20 subjects x 5 topics
INSERT INTO categories (cat_id, title, description, parent_id, slug, status, sort_order)
SELECT 1000 + n, 'Subject ' || n, 'Perf subject ' || n, NULL, 'subject-' || n, 'ACTIVE', n FROM generate_series(1, 20) n;
INSERT INTO categories (cat_id, title, description, parent_id, slug, status, sort_order)
SELECT 1100 + (p - 1) * 5 + t, 'Topic ' || p || '.' || t, 'Perf topic', 1000 + p, 'topic-' || p || '-' || t, 'ACTIVE', t
FROM generate_series(1, 20) p, generate_series(1, 5) t;

-- ---------------------------------------------------------------- organisations: 50 colleges, 1 load-test college, 100 creator workspaces
INSERT INTO organisation (id, type, name, slug, status, contact_email, contact_phone, address, created_at)
SELECT 100 + c, 'COLLEGE', 'Perf College ' || lpad(c::text, 3, '0'), 'perf-college-' || lpad(c::text, 3, '0'),
       CASE WHEN c = 50 THEN 'SUSPENDED' WHEN c = 49 THEN 'APPLIED' WHEN c = 48 THEN 'REJECTED' ELSE 'ACTIVE' END,
       'office' || c || '@perf.example.test', '9000000' || lpad(c::text, 3, '0'), 'Perf Road ' || c || ', Test City',
       now() - (c * 5 || ' days')::interval
FROM generate_series(1, 50) c;
INSERT INTO organisation (id, type, name, slug, status, contact_email, created_at)
VALUES (151, 'COLLEGE', 'Perf Load College', 'perf-load-college', 'ACTIVE', 'load@perf.example.test', now() - interval '60 days');
INSERT INTO organisation (id, type, name, slug, status, contact_email, created_at)
SELECT 200 + k, 'INDIVIDUAL', 'Perf Creator ' || lpad(k::text, 3, '0'), 'perf-creator-' || lpad(k::text, 3, '0'), 'ACTIVE',
       'creator' || k || '@perf.example.test', now() - (k * 3 || ' days')::interval
FROM generate_series(1, 100) k;

INSERT INTO department (id, organisation_id, name, join_code, status, created_at)
SELECT 1000 + (c - 1) * 8 + d, 100 + c, 'Department ' || chr(64 + d), 'D' || lpad((1000 + (c - 1) * 8 + d)::text, 8, '0'), 'ACTIVE', now() - interval '200 days'
FROM generate_series(1, 50) c, generate_series(1, 8) d;
INSERT INTO department (id, organisation_id, name, join_code, status, created_at)
SELECT 1400 + d, 151, 'Load Department ' || chr(64 + d), 'D' || lpad((1400 + d)::text, 8, '0'), 'ACTIVE', now() - interval '60 days'
FROM generate_series(1, 5) d;

-- ---------------------------------------------------------------- users: 100 college admins, 250 teachers, 100 creators, 19,500 students, 500 load-test students
CREATE TEMP TABLE seed_user AS
SELECT 1000 + (c - 1) * 2 + a AS uid, format('perf_admin_%s_%s', lpad(c::text, 2, '0'), a) AS uname, 'ADMIN'::text AS kind, c AS college, 100 + c AS org
FROM generate_series(1, 50) c, generate_series(1, 2) a
UNION ALL SELECT 2000 + (c - 1) * 5 + t, format('perf_teacher_%s_%s', lpad(c::text, 2, '0'), t), 'TEACHER', c, 100 + c
FROM generate_series(1, 50) c, generate_series(1, 5) t
UNION ALL SELECT 3000 + k, format('perf_creator_%s', lpad(k::text, 3, '0')), 'CREATOR', NULL, 200 + k
FROM generate_series(1, 100) k
UNION ALL SELECT 100000 + (c - 1) * 390 + s, format('perf_stu_%s_%s', lpad(c::text, 2, '0'), lpad(s::text, 3, '0')), 'STUDENT', c, 100 + c
FROM generate_series(1, 50) c, generate_series(1, 390) s
UNION ALL SELECT 200000 + n, format('perf_load_%s', lpad(n::text, 4, '0')), 'LOAD', 51, 151
FROM generate_series(1, 500) n;
CREATE UNIQUE INDEX ON seed_user (uid);

INSERT INTO users (user_id, first_name, last_name, username, password, phone_number, is_active, email, must_change_password, created_at, email_verified_at)
SELECT s.uid,
       (ARRAY['Aarav','Priya','Rohan','Sneha','Vikram','Anjali','Karan','Meera','Arjun','Divya','Rahul','Pooja','Amit','Neha','Sanjay','Kavya','Ravi','Isha','Manish','Tanvi',
              'आरव','प्रिया','रोहन','स्नेहा','विक्रम','अंजलि','Ahmed','Fatima','John','Maria'])[1 + pg_temp.h(s.uid, 1) % 30],
       (ARRAY['Sharma','Verma','Gupta','Singh','Patel','Reddy','Nair','Iyer','Khan','Das','Mehta','Joshi','Kulkarni','Rao','Bose','Menon','Chopra','Malhotra','Saxena','Bhat',
              'शर्मा','वर्मा','गुप्ता','सिंह','Smith','Brown'])[1 + pg_temp.h(s.uid, 2) % 26],
       s.uname, :'pwhash', '9' || lpad((pg_temp.h(s.uid, 3) % 1000000000)::text, 9, '0'),
       (pg_temp.h(s.uid, 4) % 200 <> 0 OR s.kind = 'LOAD'),
       s.uname || '@perf.example.test', false,
       now() - ((pg_temp.h(s.uid, 5) % 400) || ' days')::interval - ((pg_temp.h(s.uid, 6) % 86400) || ' seconds')::interval,
       now() - ((pg_temp.h(s.uid, 5) % 400) || ' days')::interval
FROM seed_user s;
INSERT INTO user_role (user_id, role_id) SELECT uid, 'USER' FROM seed_user;

INSERT INTO membership (id, user_id, organisation_id, role, status, registration_no, created_at, decided_at, decided_by)
SELECT s.uid, s.uid, s.org,
       CASE s.kind WHEN 'ADMIN' THEN 'COLLEGE_ADMIN' WHEN 'TEACHER' THEN 'TEACHER' WHEN 'CREATOR' THEN 'CREATOR' ELSE 'STUDENT' END,
       CASE WHEN s.kind = 'STUDENT' AND pg_temp.h(s.uid, 7) % 50 = 0 THEN 'PENDING'
            WHEN s.kind = 'STUDENT' AND pg_temp.h(s.uid, 7) % 97 = 1 THEN 'SUSPENDED' ELSE 'ACTIVE' END,
       CASE WHEN s.kind IN ('STUDENT', 'LOAD') THEN 'R' || s.org || '-' || lpad(s.uid::text, 6, '0') END,
       now() - interval '150 days', now() - interval '149 days', :admin_id
FROM seed_user s;

-- students: one department each (some two); teachers: two departments; load-test students: spread over the five load departments
INSERT INTO membership_department (membership_id, department_id)
SELECT s.uid, 1000 + (s.college - 1) * 8 + 1 + (s.uid % 8) FROM seed_user s WHERE s.kind = 'STUDENT';
INSERT INTO membership_department (membership_id, department_id)
SELECT s.uid, 1000 + (s.college - 1) * 8 + 1 + ((s.uid + 3) % 8) FROM seed_user s WHERE s.kind = 'STUDENT' AND s.uid % 5 = 0;
INSERT INTO membership_department (membership_id, department_id)
SELECT s.uid, 1000 + (s.college - 1) * 8 + d FROM seed_user s, LATERAL (VALUES (1 + (s.uid % 8)), (1 + ((s.uid + 4) % 8))) v(d) WHERE s.kind = 'TEACHER';
INSERT INTO membership_department (membership_id, department_id)
SELECT s.uid, 1401 + (s.uid % 5) FROM seed_user s WHERE s.kind = 'LOAD';

INSERT INTO creator_profile (organisation_id, display_name, bio, qualifications, subjects, created_at, updated_at)
SELECT 200 + k, 'Creator ' || k, 'Perf creator profile ' || k, 'MSc, BEd', '["maths","science"]', now() - interval '100 days', now() - interval '10 days'
FROM generate_series(1, 100) k;

-- ---------------------------------------------------------------- quizzes: 1,200 college, 600 creator (public), 200 platform, 3 load-test
-- college quiz j of college c: id 10001 + (c-1)*24 + (j-1); j%10=0 is a DRAFT, j%10=9 is ARCHIVED, the rest PUBLISHED
INSERT INTO quizzes (quiz_id, title, description, is_active, category_cat_id, owner_organisation_id, created_by, slug, status, visibility, difficulty, instructions,
                     duration_minutes, starts_at, ends_at, max_attempts, pass_marks, negative_marking, shuffle_questions, shuffle_options, price_paise, currency,
                     published_at, created_at, updated_at, hold_results, show_grades, review_mode)
SELECT 10001 + (c - 1) * 24 + (j - 1), 'College ' || c || ' quiz ' || j || ' (' || (ARRAY['Algebra','Physics','Chemistry','History','Biology','Networks','Databases','Ethics'])[1 + j % 8] || ')',
       'Perf quiz for college ' || c, (j % 10 NOT IN (0, 9)), 1101 + (c * j) % 100, 100 + c, 2000 + (c - 1) * 5 + 1 + (j % 5),
       'quiz-' || (10001 + (c - 1) * 24 + (j - 1)),
       CASE WHEN j % 10 = 0 THEN 'DRAFT' WHEN j % 10 = 9 THEN 'ARCHIVED' ELSE 'PUBLISHED' END,
       CASE WHEN j % 6 = 5 THEN 'PRIVATE' ELSE 'ORGANISATION' END,
       (ARRAY['EASY','MEDIUM','HARD'])[1 + j % 3], 'Read each question carefully.',
       30, CASE WHEN j % 5 = 1 THEN now() - ((j * 3) || ' days')::interval END, CASE WHEN j % 5 = 1 THEN now() + ((j % 7 - 3) || ' days')::interval + interval '8 days' END,
       CASE WHEN j % 4 = 0 THEN 3 END, 20, false, (j % 7 = 0), (j % 7 = 0), 0, 'INR',
       CASE WHEN j % 10 <> 0 THEN now() - ((j * 11 + c) % 300 || ' days')::interval END, now() - interval '320 days', now() - interval '20 days',
       (j % 8 = 7), true, 'FULL'
FROM generate_series(1, 50) c, generate_series(1, 24) j;

-- creator quiz j of creator k: id 12001 + (k-1)*6 + (j-1); public, published; every third one costs money
INSERT INTO quizzes (quiz_id, title, description, is_active, category_cat_id, owner_organisation_id, created_by, slug, status, visibility, difficulty, instructions,
                     duration_minutes, max_attempts, pass_marks, price_paise, currency, published_at, created_at, updated_at, public_slug, featured_rank, hold_results, show_grades, review_mode)
SELECT 12001 + (k - 1) * 6 + (j - 1), 'Creator ' || k || ' practice test ' || j || ' (' || (ARRAY['Maths','Aptitude','English','GK','Coding','Reasoning'])[1 + j % 6] || ')',
       'Public perf quiz by creator ' || k, true, 1101 + (k * j) % 100, 200 + k, 3000 + k, 'quiz-' || (12001 + (k - 1) * 6 + (j - 1)), 'PUBLISHED', 'PUBLIC',
       (ARRAY['EASY','MEDIUM','HARD'])[1 + (k + j) % 3], 'Good luck.', 20, NULL, 20, CASE WHEN (k + j) % 3 = 0 THEN 4900 ELSE 0 END, 'INR',
       now() - (((k * j) % 150) || ' days')::interval, now() - interval '200 days', now() - interval '5 days',
       'creator-quiz-' || (12001 + (k - 1) * 6 + (j - 1)), CASE WHEN k <= 12 AND j = 1 THEN k END, false, true, 'FULL'
FROM generate_series(1, 100) k, generate_series(1, 6) j;

-- platform quizzes: id 13001 + n - 1
INSERT INTO quizzes (quiz_id, title, description, is_active, category_cat_id, owner_organisation_id, created_by, slug, status, visibility, difficulty, instructions,
                     duration_minutes, max_attempts, pass_marks, price_paise, currency, published_at, created_at, updated_at, public_slug, hold_results, show_grades, review_mode)
SELECT 13000 + n, 'Platform quiz ' || n, 'Official practice quiz ' || n, true, 1101 + n % 100, :platform_org, :admin_id, 'quiz-' || (13000 + n), 'PUBLISHED',
       CASE WHEN n % 2 = 0 THEN 'PUBLIC' ELSE 'PLATFORM_MEMBERS' END, (ARRAY['EASY','MEDIUM','HARD'])[1 + n % 3], 'Official.', 25, NULL, 20, 0, 'INR',
       now() - ((n % 200) || ' days')::interval, now() - interval '250 days', now() - interval '30 days',
       CASE WHEN n % 2 = 0 THEN 'platform-quiz-' || n END, false, true, 'FULL'
FROM generate_series(1, 200) n;

-- load-test quizzes (college 151): 90001 = 20 objective questions (auto-publishes), 90002 = adds a written answer (waits for marking), 90003 = shuffled
INSERT INTO quizzes (quiz_id, title, description, is_active, owner_organisation_id, created_by, slug, status, visibility, difficulty, duration_minutes, pass_marks,
                     shuffle_questions, shuffle_options, published_at, hold_results, show_grades, review_mode)
SELECT 90000 + n, 'Load test quiz ' || n, 'Used by the k6 load test', true, 151, 2000 + 1, 'load-quiz-' || n, 'PUBLISHED', 'ORGANISATION', 'MEDIUM', 30, 20,
       (n = 3), (n = 3), now() - interval '10 days', false, true, 'FULL'
FROM generate_series(1, 3) n;
INSERT INTO quiz_assignment (quiz_id, organisation_id, department_id, assigned_by, assigned_at)
SELECT 90000 + n, 151, 1400 + d, 1001, now() - interval '9 days' FROM generate_series(1, 3) n, generate_series(1, 5) d;
-- college quizzes: assigned to two departments of the college
INSERT INTO quiz_assignment (quiz_id, organisation_id, department_id, assigned_by, assigned_at)
SELECT q.quiz_id, q.owner_organisation_id, 1000 + (q.owner_organisation_id - 101) * 8 + d, 1001 + (q.owner_organisation_id - 101) * 2, now() - interval '30 days'
FROM quizzes q, LATERAL (VALUES (1 + q.quiz_id % 8), (1 + (q.quiz_id + 3) % 8)) v(d)
WHERE q.owner_organisation_id BETWEEN 101 AND 150 AND q.visibility = 'ORGANISATION' AND q.status <> 'DRAFT';
-- a few direct-to-student assignments
INSERT INTO quiz_assignment (quiz_id, organisation_id, user_id, assigned_by, assigned_at)
SELECT q.quiz_id, q.owner_organisation_id, 100000 + (q.owner_organisation_id - 101) * 390 + 1 + (q.quiz_id % 390), 1001 + (q.owner_organisation_id - 101) * 2, now() - interval '20 days'
FROM quizzes q WHERE q.owner_organisation_id BETWEEN 101 AND 150 AND q.visibility = 'PRIVATE' AND q.status <> 'DRAFT';

-- ---------------------------------------------------------------- questions: 10 per quiz (20 per load quiz); id = quiz_id * 100 + position
-- bulk mix: positions 1-6 single choice, 7 multiple choice, 8 true/false, 9 short answer, 10 single choice
-- load quiz 90002 has a written (descriptive) answer at position 20
CREATE TEMP TABLE seed_q AS
SELECT q.quiz_id, p.pos, q.quiz_id * 100 + p.pos AS qid, q.owner_organisation_id AS org, q.created_by,
       CASE WHEN q.quiz_id = 90002 AND p.pos = 20 THEN 'DESCRIPTIVE'
            WHEN p.pos IN (7, 17) THEN 'MULTIPLE_CHOICE' WHEN p.pos IN (8, 18) THEN 'TRUE_FALSE' WHEN p.pos IN (9, 19) THEN 'SHORT_ANSWER' ELSE 'SINGLE_CHOICE' END AS type
FROM quizzes q, LATERAL generate_series(1, CASE WHEN q.quiz_id >= 90000 THEN 20 ELSE 10 END) p(pos);

INSERT INTO questions (ques_id, question, owner_organisation_id, created_by, type, marks, negative_marks, status, category_id, created_at, updated_at)
SELECT s.qid, 'Question ' || s.pos || ' of quiz ' || s.quiz_id || ': pick the right statement about topic ' || (s.qid % 97), s.org, s.created_by, s.type,
       CASE WHEN s.quiz_id >= 90000 THEN 5 ELSE 5 END, 0, 'ACTIVE', 1101 + s.qid % 100, now() - interval '200 days', now() - interval '20 days'
FROM seed_q s;

INSERT INTO question_option (id, question_id, position, text, is_correct)
SELECT s.qid * 10 + o.pos, s.qid, o.pos, 'Option ' || o.pos || ' for ' || s.qid,
       CASE s.type WHEN 'MULTIPLE_CHOICE' THEN o.pos IN (1, 3) ELSE o.pos = 1 + s.qid % 4 END
FROM seed_q s, LATERAL generate_series(1, CASE s.type WHEN 'TRUE_FALSE' THEN 2 ELSE 4 END) o(pos)
WHERE s.type IN ('SINGLE_CHOICE', 'MULTIPLE_CHOICE', 'TRUE_FALSE');
UPDATE question_option o SET is_correct = (o.position = 1 + o.question_id % 2) FROM seed_q s WHERE s.qid = o.question_id AND s.type = 'TRUE_FALSE';
INSERT INTO question_accepted_answer (question_id, answer, case_sensitive)
SELECT s.qid, a.txt, false FROM seed_q s, LATERAL (VALUES ('answer ' || s.qid % 50), ('ans ' || s.qid % 50)) a(txt) WHERE s.type = 'SHORT_ANSWER';
INSERT INTO quiz_question (quiz_id, question_id, position) SELECT quiz_id, qid, pos FROM seed_q;

-- the frozen snapshot of every quiz, built once and copied into each attempt (like the engine does when an attempt starts)
CREATE TEMP TABLE seed_snap AS
SELECT s.quiz_id,
       jsonb_build_object('negativeMarking', false, 'passMarks', 20, 'questions', jsonb_agg(
           jsonb_build_object('id', s.qid, 'type', s.type, 'text', q.question, 'imageKey', NULL, 'marks', 5, 'negativeMarks', 0, 'explanation', NULL,
               'options', COALESCE((SELECT jsonb_agg(jsonb_build_object('id', o.id, 'position', o.position, 'text', o.text, 'correct', o.is_correct) ORDER BY o.position)
                                    FROM question_option o WHERE o.question_id = s.qid), '[]'::jsonb),
               'acceptedAnswers', COALESCE((SELECT jsonb_agg(jsonb_build_object('answer', a.answer, 'caseSensitive', a.case_sensitive))
                                            FROM question_accepted_answer a WHERE a.question_id = s.qid), '[]'::jsonb))
           ORDER BY s.pos)) AS snapshot,
       jsonb_agg(s.qid ORDER BY s.pos) AS qorder,
       COALESCE(jsonb_object_agg(s.qid::text, (SELECT jsonb_agg(o.id ORDER BY o.position) FROM question_option o WHERE o.question_id = s.qid))
                FILTER (WHERE EXISTS (SELECT 1 FROM question_option o WHERE o.question_id = s.qid)), '{}'::jsonb) AS oorder,
       count(*) AS n_questions
FROM seed_q s JOIN questions q ON q.ques_id = s.qid
GROUP BY s.quiz_id;
CREATE UNIQUE INDEX ON seed_snap (quiz_id);

-- ---------------------------------------------------------------- attempts: 200,000 (60% college quizzes, 40% public quizzes)
-- attempt i: a college quiz of a random college (a student of that college) or a public quiz (any student)
CREATE TEMP TABLE seed_att AS
WITH g AS (
    SELECT i, pg_temp.h(i, 11) AS h1, pg_temp.h(i, 12) AS h2, pg_temp.h(i, 13) AS h3, pg_temp.h(i, 14) AS h4 FROM generate_series(1, 200000) i
), pick AS (
    SELECT i, h1, h2, h3, h4,
           CASE WHEN i % 10 < 6 THEN
                    10001 + (h1 % 50) * 24 + (CASE WHEN (1 + h2 % 24) % 10 = 0 THEN (h2 % 24) - 1 ELSE h2 % 24 END)
                WHEN h2 % 800 < 600 THEN 12001 + h2 % 800
                ELSE 13001 + (h2 % 800 - 600) END AS quiz_id,
           CASE WHEN i % 10 < 6 THEN 100000 + (h1 % 50) * 390 + 1 + h3 % 390 ELSE 100001 + h3 % 19500 END AS user_id
    FROM g
), numbered AS (
    SELECT p.*, q.owner_organisation_id AS org_id, q.status AS quiz_status, q.created_by AS quiz_owner,
           row_number() OVER (PARTITION BY p.quiz_id, p.user_id ORDER BY p.i) AS attempt_no,
           count(*) OVER (PARTITION BY p.quiz_id, p.user_id) AS n_for_pair
    FROM pick p JOIN quizzes q ON q.quiz_id = p.quiz_id
)
SELECT i, quiz_id, user_id, org_id, attempt_no, h1, h2, h3, h4,
       CASE WHEN attempt_no = n_for_pair AND h4 % 40 = 0 THEN 'IN_PROGRESS'
            WHEN h4 % 100 < 84 THEN 'PUBLISHED' WHEN h4 % 100 < 91 THEN 'EVALUATED' ELSE 'SUBMITTED' END AS status
FROM numbered;
CREATE UNIQUE INDEX ON seed_att (i);

CREATE TEMP TABLE seed_att2 AS
SELECT a.*,
       CASE WHEN a.status = 'IN_PROGRESS' THEN
                 now() - CASE WHEN a.h1 % 4 = 0 THEN ((a.h2 % 25) || ' minutes')::interval ELSE ((1 + a.h2 % 30) || ' days')::interval END
            ELSE now() - ((power(a.h1 / 2147483648.0, 2) * 365)::numeric(8, 3) || ' days')::interval - ((a.h2 % 86400) || ' seconds')::interval END AS started_at,
       (a.h3 % 101) AS pct
FROM seed_att a;
CREATE UNIQUE INDEX ON seed_att2 (i);

-- the old results table (it feeds the popularity counts and the old endpoints): one row per published attempt
INSERT INTO quiz_results (quiz_res_id, user_id, total_obtained_marks, attempt_datetime, quiz_quiz_id, attempted_at)
SELECT a.i, a.user_id, (a.pct * 0.5)::real, to_char(a.started_at AT TIME ZONE 'Asia/Kolkata', 'YYYY-MM-DD HH24:MI:SS'), a.quiz_id, a.started_at + interval '15 minutes'
FROM seed_att2 a WHERE a.status = 'PUBLISHED';

INSERT INTO quiz_attempt (id, quiz_id, user_id, organisation_id, attempt_no, status, started_at, deadline_at, submitted_at, submit_reason, evaluated_at, published_at,
                          question_order, option_order, question_snapshot, score, max_score, correct_count, incorrect_count, attempted_count, unattempted_count,
                          pending_count, time_taken_seconds, passed, event_count, integrity_count, legacy_result_id, verification_code, grade, percentage)
SELECT a.i, a.quiz_id, a.user_id, a.org_id, a.attempt_no, a.status, a.started_at, a.started_at + interval '30 minutes',
       CASE WHEN a.status <> 'IN_PROGRESS' THEN a.started_at + (600 + a.h2 % 1100 || ' seconds')::interval END,
       CASE WHEN a.status <> 'IN_PROGRESS' THEN (ARRAY['MANUAL','MANUAL','MANUAL','TIME_UP','AUTO_SERVER'])[1 + a.h1 % 5] END,
       CASE WHEN a.status IN ('EVALUATED', 'PUBLISHED') THEN a.started_at + (700 + a.h2 % 1100 || ' seconds')::interval END,
       CASE WHEN a.status = 'PUBLISHED' THEN a.started_at + (800 + a.h2 % 1100 || ' seconds')::interval END,
       s.qorder, s.oorder, s.snapshot,
       CASE WHEN a.status <> 'IN_PROGRESS' THEN round(a.pct * 0.5, 2) END, CASE WHEN a.status <> 'IN_PROGRESS' THEN 50 END,
       CASE WHEN a.status <> 'IN_PROGRESS' THEN (a.pct / 10) END, CASE WHEN a.status <> 'IN_PROGRESS' THEN GREATEST(0, 9 - (a.pct / 10)) END,
       CASE WHEN a.status <> 'IN_PROGRESS' THEN 9 END, CASE WHEN a.status <> 'IN_PROGRESS' THEN 1 END,
       CASE WHEN a.status = 'SUBMITTED' THEN 1 WHEN a.status <> 'IN_PROGRESS' THEN 0 END,
       CASE WHEN a.status <> 'IN_PROGRESS' THEN 600 + a.h2 % 1100 END,
       CASE WHEN a.status <> 'IN_PROGRESS' THEN a.pct >= 40 END,
       a.h1 % 6, a.h1 % 3,
       CASE WHEN a.status = 'PUBLISHED' THEN a.i END,
       CASE WHEN a.status = 'PUBLISHED' THEN 'QM-' || upper(lpad(to_hex(a.i), 8, '0')) END,
       CASE WHEN a.status = 'PUBLISHED' THEN (CASE WHEN a.pct >= 90 THEN 'A+' WHEN a.pct >= 80 THEN 'A' WHEN a.pct >= 70 THEN 'B' WHEN a.pct >= 60 THEN 'C' WHEN a.pct >= 50 THEN 'D' ELSE 'F' END) END,
       CASE WHEN a.status = 'PUBLISHED' THEN a.pct END
FROM seed_att2 a JOIN seed_snap s ON s.quiz_id = a.quiz_id;

-- ---------------------------------------------------------------- saved answers: one row per question (an unfinished attempt has its first four)
INSERT INTO attempt_answer (attempt_id, question_id, selected_option_ids, text_answer, marked_for_review, visited, answered_at, auto_marks, is_correct)
SELECT a.i, s.qid,
       CASE s.type WHEN 'SHORT_ANSWER' THEN '[]'::jsonb
                   WHEN 'MULTIPLE_CHOICE' THEN jsonb_build_array(s.qid * 10 + 1, s.qid * 10 + 3)
                   WHEN 'TRUE_FALSE' THEN jsonb_build_array(s.qid * 10 + 1 + (a.i + s.pos) % 2)
                   ELSE jsonb_build_array(s.qid * 10 + 1 + (a.i + s.pos) % 4) END,
       CASE WHEN s.type = 'SHORT_ANSWER' THEN 'answer ' || (s.qid % 50) END,
       (a.h1 + s.pos) % 17 = 0, true, a.started_at + (s.pos || ' minutes')::interval,
       CASE WHEN a.status <> 'IN_PROGRESS' THEN CASE WHEN (a.i + s.pos) % 4 = 0 THEN 5 ELSE 0 END END,
       CASE WHEN a.status <> 'IN_PROGRESS' THEN (a.i + s.pos) % 4 = 0 END
FROM seed_att2 a JOIN seed_q s ON s.quiz_id = a.quiz_id
WHERE a.status <> 'IN_PROGRESS' OR s.pos <= 4;

-- integrity events: about 100,000 over 30,000 attempts
INSERT INTO attempt_event (attempt_id, type, occurred_at, details)
SELECT a.i, (ARRAY['TAB_HIDDEN','TAB_VISIBLE','FULLSCREEN_EXIT','COPY_BLOCKED','LEAVE_PAGE','BLUR'])[1 + (a.i + e) % 6], a.started_at + (e * 2 || ' minutes')::interval, NULL
FROM seed_att2 a, generate_series(1, 4) e WHERE a.i % 7 = 0;

-- certificates: a fifth of the passed, published attempts
INSERT INTO certificate (attempt_id, user_id, organisation_id, verification_code, issued_by, issued_at, status)
SELECT a.i, a.user_id, a.org_id, 'CT-' || upper(lpad(to_hex(a.i), 8, '0')), :admin_id, a.started_at + interval '1 hour', 'ISSUED'
FROM seed_att2 a WHERE a.status = 'PUBLISHED' AND a.pct >= 40 AND a.i % 5 = 0;

-- ---------------------------------------------------------------- payments: 20,000 on the paid creator quizzes (one payment per student and quiz)
CREATE TEMP TABLE seed_paid AS
SELECT q.quiz_id, q.created_by AS seller, row_number() OVER (ORDER BY q.quiz_id) AS n FROM quizzes q WHERE q.visibility = 'PUBLIC' AND q.price_paise > 0;
CREATE TEMP TABLE seed_pay AS
SELECT i, p.quiz_id, p.seller, 100001 + ((i / (SELECT count(*) FROM seed_paid) * 177 + p.n * 13) % 19500) AS user_id,
       (ARRAY['PAID','PAID','PAID','PAID','PAID','PAID','PAID','PAID','FAILED','CANCELLED','PENDING','REFUNDED','PARTIALLY_REFUNDED'])[1 + pg_temp.h(i, 21) % 13] AS status,
       now() - ((pg_temp.h(i, 22) % 300) || ' days')::interval - ((pg_temp.h(i, 23) % 86400) || ' seconds')::interval AS at
FROM generate_series(1, 20000) i JOIN seed_paid p ON p.n = 1 + i % (SELECT count(*) FROM seed_paid);
INSERT INTO payment (id, public_ref, user_id, quiz_id, seller_user_id, amount_paise, currency, gateway, status, gateway_session_id, gateway_payment_intent_id,
                     commission_rate, commission_paise, seller_amount_paise, refunded_paise, idempotency_key, created_at, updated_at, paid_at)
SELECT i, 'PAY-' || upper(lpad(to_hex(i), 8, '0')), user_id, quiz_id, seller, 4900, 'INR', 'DEMO', status, 'cs_perf_' || i, 'pi_perf_' || i, 20, 980, 3920,
       CASE status WHEN 'REFUNDED' THEN 4900 WHEN 'PARTIALLY_REFUNDED' THEN 1000 ELSE 0 END, 'perf-idem-' || i, at, at,
       CASE WHEN status IN ('PAID', 'REFUNDED', 'PARTIALLY_REFUNDED') THEN at + interval '1 minute' END
FROM seed_pay;
INSERT INTO creator_earning (payment_id, seller_user_id, gross_paise, commission_paise, net_paise, refunded_paise, status, created_at, updated_at)
SELECT p.id, p.seller_user_id, p.amount_paise, p.commission_paise, p.seller_amount_paise, LEAST(p.refunded_paise, p.seller_amount_paise),
       (ARRAY['HELD','PENDING','AVAILABLE','PAID_OUT'])[1 + p.id % 4], p.created_at, p.created_at
FROM payment p WHERE p.status IN ('PAID', 'REFUNDED', 'PARTIALLY_REFUNDED');
INSERT INTO refund (payment_id, amount_paise, reason, status, origin, requested_by, requested_at, decided_at, processed_at)
SELECT p.id, p.refunded_paise, 'Perf refund', 'PROCESSED', 'REQUEST', p.user_id, p.created_at + interval '2 days', p.created_at + interval '3 days', p.created_at + interval '3 days'
FROM payment p WHERE p.refunded_paise > 0;
INSERT INTO refund (payment_id, amount_paise, reason, status, origin, requested_by, requested_at)
SELECT p.id, 4900, 'Perf open refund request', 'REQUESTED', 'REQUEST', p.user_id, now() - interval '1 day'
FROM payment p WHERE p.status = 'PAID' AND p.id % 40 = 0;
INSERT INTO settlement (seller_user_id, payment_id, amount_paise, gateway, reference, status, created_at)
SELECT p.seller_user_id, p.id, p.seller_amount_paise, 'DEMO', 'perf-settle-' || p.id, 'SIMULATED', p.created_at + interval '10 days'
FROM payment p WHERE p.status = 'PAID' AND p.id % 5 = 0;

-- ---------------------------------------------------------------- learning items: 10,000
INSERT INTO learning_item (kind, owner_type, organisation_id, author_user_id, title, slug, summary, body_html, category_id, tags, difficulty, reading_minutes, visibility, status,
                           review_note, submitted_at, published_at, taken_down_reason, status_before_takedown, view_count, download_count, created_at, updated_at)
SELECT k.kind, k.owner_type, k.org, k.author, 'Perf ' || lower(k.kind) || ' ' || n || ' on ' || (ARRAY['algebra','chemistry','history','networks','biology','ethics','physics','grammar'])[1 + n % 8],
       'perf-' || lower(k.kind) || '-' || n, 'A short summary about topic ' || n % 97 || ' for revision.',
       '<p>' || repeat('This lesson explains topic ' || n % 97 || ' with examples, practice questions and a short summary for revision. ', 8) || '</p>',
       1101 + n % 100, ARRAY['tag' || n % 20, 'tag' || (n + 7) % 20], (ARRAY['EASY','MEDIUM','HARD'])[1 + n % 3], 3 + n % 20,
       CASE WHEN k.owner_type = 'COLLEGE' THEN (ARRAY['PUBLIC','COLLEGE','DEPARTMENT'])[1 + n % 3] ELSE 'PUBLIC' END,
       k.status, CASE WHEN k.status = 'REJECTED' THEN 'Please add more detail.' END,
       CASE WHEN k.status <> 'DRAFT' THEN now() - ((n % 300) || ' days')::interval - interval '1 day' END,
       CASE WHEN k.status IN ('PUBLISHED', 'UNPUBLISHED', 'TAKEN_DOWN', 'ARCHIVED') THEN now() - ((n % 300) || ' days')::interval END,
       CASE WHEN k.status = 'TAKEN_DOWN' THEN 'Perf takedown' END, CASE WHEN k.status = 'TAKEN_DOWN' THEN 'PUBLISHED' END,
       (n * 37) % 5000, CASE WHEN k.kind = 'NOTE' THEN (n * 11) % 800 ELSE 0 END, now() - ((n % 320) || ' days')::interval, now() - ((n % 100) || ' days')::interval
FROM generate_series(1, 10000) n
CROSS JOIN LATERAL (SELECT (ARRAY['TUTORIAL','BLOG','NOTE'])[1 + n % 3] AS kind,
                           CASE WHEN n % 10 < 2 THEN 'PLATFORM' WHEN n % 10 < 6 THEN 'CREATOR' ELSE 'COLLEGE' END AS owner_type,
                           CASE WHEN n % 10 < 2 THEN :platform_org WHEN n % 10 < 6 THEN 200 + 1 + n % 100 ELSE 100 + 1 + n % 47 END AS org,
                           CASE WHEN n % 10 < 2 THEN :admin_id WHEN n % 10 < 6 THEN 3000 + 1 + n % 100 ELSE 2000 + (n % 47) * 5 + 1 + n % 5 END AS author,
                           (ARRAY['PUBLISHED','PUBLISHED','PUBLISHED','PUBLISHED','PUBLISHED','PUBLISHED','PUBLISHED','IN_REVIEW','DRAFT','REJECTED','UNPUBLISHED','ARCHIVED','TAKEN_DOWN'])[1 + pg_temp.h(n, 31) % 13] AS status) k;
INSERT INTO learning_item_department (item_id, department_id)
SELECT i.id, 1000 + (i.organisation_id - 101) * 8 + 1 + i.id % 8 FROM learning_item i WHERE i.owner_type = 'COLLEGE' AND i.visibility = 'DEPARTMENT' AND i.organisation_id BETWEEN 101 AND 147;
INSERT INTO learning_item_quiz (item_id, quiz_id) SELECT i.id, 12001 + i.id % 600 FROM learning_item i WHERE i.id % 6 = 0 AND i.owner_type = 'CREATOR';

-- ---------------------------------------------------------------- exports: 5,000 files asked for by staff
INSERT INTO export_job (user_id, report_key, filters, scope, format, status, row_count, storage_key, size_bytes, created_at, started_at, finished_at, expires_at, error)
SELECT u.uid, (ARRAY['results','results-by-quiz','student-history','payments','users','emails'])[1 + n % 6], '{}'::jsonb,
       jsonb_build_object('kind', 'COLLEGE_ADMIN', 'organisationId', u.org), (ARRAY['CSV','XLSX','PDF'])[1 + n % 3],
       CASE WHEN n % 20 = 0 THEN 'FAILED' WHEN n % 50 = 1 THEN 'QUEUED' ELSE 'DONE' END,
       n * 7 % 20000, CASE WHEN n % 20 <> 0 AND n % 50 <> 1 THEN 'perf-export-' || n END, n * 311 % 900000,
       now() - ((n % 60) || ' days')::interval, now() - ((n % 60) || ' days')::interval, now() - ((n % 60) || ' days')::interval + interval '5 seconds',
       CASE WHEN n % 20 <> 0 AND n % 50 <> 1 THEN now() - ((n % 60) || ' days')::interval + interval '7 days' END,
       CASE WHEN n % 20 = 0 THEN 'Perf failure' END
FROM generate_series(1, 5000) n JOIN seed_user u ON u.uid = 1000 + (n % 100) + 1 AND u.kind = 'ADMIN';

-- ---------------------------------------------------------------- emails: 100,000 in the outbox
INSERT INTO email_outbox (organisation_id, template, to_address, to_name, subject, body_text, body_html, status, attempts, next_attempt_at, last_error, provider_used, created_at, sent_at, created_by, dedupe_key)
SELECT u.org, t.tpl, u.uname || '@perf.example.test', 'Perf User', 'Perf mail ' || n || ' (' || t.tpl || ')', repeat('Hello, this is a perf mail body. ', 4),
       '<p>' || repeat('Hello, this is a perf mail body. ', 4) || '</p>', t.st, CASE WHEN t.st = 'SENT' THEN 1 WHEN t.st = 'QUEUED' THEN 0 ELSE 3 END,
       now() - ((n % 90) || ' days')::interval, CASE WHEN t.st = 'FAILED' THEN 'Perf provider error' END, CASE WHEN t.st = 'SENT' THEN 'DEV' END,
       now() - ((n % 90) || ' days')::interval - ((n % 3600) || ' seconds')::interval,
       CASE WHEN t.st = 'SENT' THEN now() - ((n % 90) || ' days')::interval END, NULL, 'perf-mail-' || n
FROM generate_series(1, 100000) n
JOIN seed_user u ON u.uid = 100000 + (n * 7) % 19500 + 1
CROSS JOIN LATERAL (SELECT (ARRAY['attempt-submitted','exam-reminder','email-verify','password-reset','member-invite','certificate-issued','payment-receipt','learning-approved'])[1 + n % 8] AS tpl,
                           (ARRAY['SENT','SENT','SENT','SENT','SENT','SENT','SENT','SENT','SENT','FAILED','QUEUED','SKIPPED_PREFERENCE','CANCELLED'])[1 + pg_temp.h(n, 41) % 13] AS st) t;

-- audit log, contact messages, media library, tokens
INSERT INTO audit_log (at, actor_user_id, organisation_id, action, target_type, target_id, details)
SELECT now() - ((n % 200) || ' days')::interval - ((n % 86400) || ' seconds')::interval, 1001 + (n % 100), 101 + n % 50,
       (ARRAY['QUIZ_PUBLISHED','MEMBER_ADDED','MEMBER_REMOVED','RESULTS_PUBLISHED','SETTINGS_CHANGED'])[1 + n % 5], 'QUIZ', 10001 + n % 1200, 'Perf audit row ' || n
FROM generate_series(1, 100000) n;
INSERT INTO contact_message (name, email, subject, message, status, created_at, ip)
SELECT 'Visitor ' || n, 'visitor' || n || '@perf.example.test', 'Question ' || n, repeat('Please tell me more about the service. ', 5), (ARRAY['NEW','READ','ARCHIVED'])[1 + n % 3],
       now() - ((n % 200) || ' days')::interval, '10.0.0.' || (n % 250) FROM generate_series(1, 2000) n;
INSERT INTO media_asset (storage_key, original_name, content_type, size_bytes, width, height, uploaded_by, uploaded_at, organisation_id)
SELECT 'perf-media-' || n || '.png', 'image-' || n || '.png', 'image/png', 20000 + n, 800, 600, :admin_id, now() - ((n % 300) || ' days')::interval, CASE WHEN n % 2 = 0 THEN 200 + 1 + n % 100 END
FROM generate_series(1, 3000) n;
INSERT INTO auth_token (user_id, purpose, token_hash, expires_at, used_at, created_at)
SELECT 100001 + n % 19500, (ARRAY['PASSWORD_RESET','EMAIL_VERIFY'])[1 + n % 2], md5('perf' || n) || md5('tok' || n), now() + interval '1 day', CASE WHEN n % 3 = 0 THEN now() END, now() - interval '1 hour'
FROM generate_series(1, 5000) n;

-- ---------------------------------------------------------------- sequences, marker, statistics
DO $seq$
DECLARE r record;
BEGIN
    FOR r IN SELECT * FROM (VALUES ('users', 'user_id'), ('organisation', 'id'), ('department', 'id'), ('categories', 'cat_id'), ('membership', 'id'), ('quizzes', 'quiz_id'),
                                   ('questions', 'ques_id'), ('question_option', 'id'), ('quiz_attempt', 'id'), ('quiz_results', 'quiz_res_id'), ('attempt_answer', 'id'),
                                   ('payment', 'id'), ('learning_item', 'id'), ('email_outbox', 'id'), ('audit_log', 'id'), ('quiz_question', 'id'), ('quiz_assignment', 'id'),
                                   ('certificate', 'id'), ('attempt_event', 'id'), ('export_job', 'id'), ('media_asset', 'id')) t(tbl, col) LOOP
        EXECUTE format('SELECT setval(pg_get_serial_sequence(%L, %L), GREATEST((SELECT max(%I) FROM %I), 1))', r.tbl, r.col, r.col, r.tbl);
    END LOOP;
END
$seq$;

CREATE TABLE perf_seed_marker (seeded_at timestamptz NOT NULL DEFAULT now(), note text);
INSERT INTO perf_seed_marker (note) VALUES ('seed.sql v1: 51 colleges, 100 creators, 20450 users, 2003 quizzes, 200k attempts, 2M answers');

-- statistics of this schema only
DO $an$
DECLARE r record;
BEGIN
    FOR r IN SELECT tablename FROM pg_tables WHERE schemaname = current_schema() LOOP
        EXECUTE format('ANALYZE %I', r.tablename);
    END LOOP;
END
$an$;

SELECT 'users' AS t, count(*) FROM users UNION ALL SELECT 'quizzes', count(*) FROM quizzes UNION ALL SELECT 'questions', count(*) FROM questions
UNION ALL SELECT 'quiz_attempt', count(*) FROM quiz_attempt UNION ALL SELECT 'attempt_answer', count(*) FROM attempt_answer UNION ALL SELECT 'email_outbox', count(*) FROM email_outbox
UNION ALL SELECT 'payment', count(*) FROM payment UNION ALL SELECT 'learning_item', count(*) FROM learning_item UNION ALL SELECT 'export_job', count(*) FROM export_job
UNION ALL SELECT 'quiz_results', count(*) FROM quiz_results UNION ALL SELECT 'audit_log', count(*) FROM audit_log;
