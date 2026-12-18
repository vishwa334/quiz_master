# Quiz Master: Database Audit (Phase 2)

Workload: 20261218-0001 · Date: 2026-12-18 · Source: `main` @ `bcc8850` · Author: Sonnet (medium), read-only audit

## 0. Scope and limits (read first)

| Item | State |
|---|---|
| Method | Schema **derived from JPA entities only** (`models/*.java`, Spring Boot 2.7.3, Hibernate default naming, `MySQL5InnoDBDialect`). |
| Not done | MySQL is not running. No `SHOW CREATE TABLE`, no row counts, no data inspection, no migration dry run. Column names and types below are **inferred**; real DDL may differ (for example if tables were created by an older entity version, since `ddl-auto=update` never drops or alters existing columns). |
| Config | `application.properties`: `ddl-auto=update`, DB `exam-portal` on port 3307, user `root`, `createDatabaseIfNotExist=true`. The password is hard-coded in the file and is deliberately **not** reproduced here. |
| Evidence tags | "Confirmed (code read)" = visible in source. "Suspected (needs runtime)" = depends on Hibernate/MySQL behaviour that was not executed. |
| Paths | All source paths are relative to `D:\quiz_master\quiz-master-backend\src\main\java\com\project\quizmasterbackend\` (shortened to `…\`). |

## 1. Inferred schema, table by table

Naming: Spring Boot `SpringPhysicalNamingStrategy` (camelCase to snake_case). `@ManyToOne` without `@JoinColumn` gives `<property>_<referenced pk column>`.

### 1.1 `users` (`models\User.java:225-260`)

| Column | Type (inferred) | Null | Notes |
|---|---|---|---|
| user_id | bigint, PK, auto_increment | NO | `private long userId` (primitive), IDENTITY |
| first_name, last_name | varchar(255) | YES | |
| username | varchar(255), UNIQUE | YES | `unique=true` (line 239); nullable, so a null username is allowed |
| password | varchar(255) | YES | BCrypt hash; nullable |
| phone_number | varchar(255) | YES | not unique, no format |
| is_active | bit(1) | NO | primitive boolean, default `true` in Java |

Relations: M:N `roles` via `user_role`, **EAGER, cascade ALL** (line 251). No created/updated timestamps, no email.

### 1.2 `roles` (`models\Role.java:198-206`)

| Column | Type | Null | Notes |
|---|---|---|---|
| role_name | varchar(255), PK | NO | natural key ("USER", "ADMIN") |
| role_description | varchar(255) | YES | |

### 1.3 `user_role` (join table, `User.java:252-259`)

| Column | Type | Null | Notes |
|---|---|---|---|
| user_id | bigint, FK to users | NO | part of composite PK (Set mapping) |
| role_id | varchar(255), FK to roles.role_name | NO | part of composite PK; misleading name (holds a role name) |

### 1.4 `categories` (`models\Category.java:16-31`)

| Column | Type | Null |
|---|---|---|
| cat_id | bigint PK auto_increment | NO |
| title | varchar(255) | YES |
| description | varchar(255) | YES |

Relation: 1:N `quizzes` (`mappedBy=category`, **cascade ALL**, lazy by default).

### 1.5 `quizzes` (`models\Quiz.java:120-148`)

| Column | Type | Null | Notes |
|---|---|---|---|
| quiz_id | bigint PK auto_increment | NO | |
| title | varchar(255) | YES | |
| description | varchar(5000) | YES | |
| is_active | bit(1) | NO | Java field `iActive` (see DB-16) |
| num_of_questions | int | NO | denormalised counter |
| category_cat_id | bigint FK to categories | YES | **EAGER** `@ManyToOne`; auto-named |

Relations: `questions` and `quizResults` are both **EAGER + cascade ALL** (lines 142-148).

### 1.6 `questions` (`models\Question.java:71-100`)

| Column | Type | Null | Notes |
|---|---|---|---|
| ques_id | bigint PK auto_increment | NO | |
| question | varchar(5000) | YES | field `content` |
| image | varchar(255) | YES | path or URL string |
| option1..option4 | varchar(255) each | YES | fixed four options as columns |
| answer | varchar(255) | YES | stores the label `"option1"`..`"option4"` |
| quiz_quiz_id | bigint FK to quizzes | YES | EAGER `@ManyToOne` |

### 1.7 `quiz_results` (`models\QuizResult.java:161-178`)

| Column | Type | Null | Notes |
|---|---|---|---|
| quiz_res_id | bigint PK auto_increment | NO | |
| user_id | bigint | YES | **plain column, no FK** |
| total_obtained_marks | float | NO | primitive float |
| attempt_datetime | varchar(255) | YES | **String** ("YYYY-MM-DD HH:MM:SS") |
| quiz_quiz_id | bigint FK to quizzes | YES | EAGER |

### 1.8 Relationship summary

```
categories 1--N quizzes 1--N questions
                    quizzes 1--N quiz_results  ..(no FK).. users.user_id
users N--M roles (user_role)
```

Explicit indexes: **none** (no `@Index`, no `@Table(indexes=...)`). Implicit: PKs, `users.username` unique index, and the InnoDB indexes MySQL creates automatically for each FK column. `quiz_results.user_id` has no FK and therefore **no index at all**.

## 2. Findings

Priority: Critical / High / Medium / Low. Complexity: Small / Medium / Large.

### DB-01 `quiz_results.user_id` has no foreign key
- **Location:** `…\models\QuizResult.java:168-169`
- **Problem:** `userId` is a plain `Long`; no relation to `User`, so no FK, no index.
- **Why it matters:** results can reference users that do not exist or are later deleted; reads by user (`findByUserId`, `QuizResultRepository.java:10`) do a full table scan; a client can write any `userId` (see API-01).
- **Fix:** replace with `@ManyToOne(fetch=LAZY) User user` (column `user_id`, NOT NULL, FK, index). In the target model use `quiz_attempts.user_id` (section 4). Backfill: orphan rows must be inspected before adding the FK.
- **Priority:** High · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** repository test that saving a result for a missing user fails; query-plan check that `findByUser` uses the index; migration dry run reporting orphan `user_id` values.

### DB-02 `attempt_datetime` stored as a String
- **Location:** `…\models\QuizResult.java:174-175`; written at `…\controllers\QuizResultController.java:55-56`
- **Problem:** timestamp saved as text, hard-coded to `Asia/Kolkata`, seconds only, built by string `substring(0,8)`.
- **Why it matters:** cannot be range-queried, sorted or indexed reliably; time zone is lost; any format drift breaks ordering; the project rule is YYYY-MM-DD dates.
- **Fix:** `started_at` / `submitted_at` as `DATETIME(3)` stored in UTC (`Instant`), converted at the edge; migrate old strings with an explicit zone assumption (Asia/Kolkata) documented in the migration.
- **Priority:** Medium · **Complexity:** Small · **Evidence:** Confirmed (code read)
- **Tests:** round-trip test of a stored timestamp; ordering test across a day boundary; migration test converting sample strings.

### DB-03 `user_role` cascades ALL onto `roles`
- **Location:** `…\models\User.java:251`
- **Problem:** `@ManyToMany(cascade = ALL)` means PERSIST/MERGE/REMOVE on a user propagate to the shared `Role` rows.
- **Why it matters:** deleting a user (not exposed today, but any future delete or admin user-management) would issue a delete on the shared `ADMIN`/`USER` role row, fail on FK or remove the role for everyone. A merge with an edited role payload would rewrite the role. Registration only works because the role entity is managed in the request's EntityManager (open-in-view default); that coupling is fragile.
- **Fix:** remove the cascade (keep none, or MERGE only if proven needed); roles are reference data managed separately. Target model uses a `user_roles` link table keyed by role id.
- **Priority:** High · **Complexity:** Small · **Evidence:** Confirmed (code read) for the mapping; the delete failure mode is Suspected (needs runtime)
- **Tests:** integration test deleting a user must leave both roles intact; registration test with open-in-view disabled.

### DB-04 `num_of_questions` counter drifts
- **Location:** `…\services\implementation\QuestionServiceImpl.java:24-30` (increment), `:47-50` (delete does not decrement); also overwritten by `QuizServiceImpl.updateQuiz` (`:34-37`) from client JSON
- **Problem:** the counter is incremented on add, never decremented on delete, and replaced by whatever the client sends on quiz PUT. The two writes in `addQuestion` are not atomic.
- **Why it matters:** the displayed count disagrees with the real question set; scoring uses `quiz.getQuestions().size()` (`QuizResultController.java:34`) so two different "question counts" exist.
- **Fix:** drop the column and compute `COUNT(*)` (or a DB view); if kept for speed, maintain it in the same transaction and ignore the client value.
- **Priority:** Medium · **Complexity:** Small · **Evidence:** Confirmed (code read)
- **Tests:** add 3 / delete 1 / assert count 2; PUT quiz with a forged count must not change it.

### DB-05 Category delete cascades to quizzes, questions and results
- **Location:** `…\models\Category.java:29`, `…\models\Quiz.java:142-148`, `…\services\implementation\CategoryServiceImpl.java:38-41`
- **Problem:** `Category -> quizzes` ALL, `Quiz -> questions` ALL, `Quiz -> quizResults` ALL. One DELETE on a category removes every quiz in it, all their questions and **all student results**.
- **Why it matters:** irreversible data loss from a single admin click; no soft delete, no confirmation of dependants, no audit. Results are the business record students and colleges rely on.
- **Fix:** remove cascade REMOVE from category and from quiz-to-results; block delete when dependants exist (return 409) or archive via `deleted_at`/`status`. Per the org rule a new restriction should be an admin setting defaulting to current behaviour: add setting `allow_cascade_category_delete` (default `true`) and add an archive path alongside it.
- **Priority:** Critical · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** delete category with quizzes returns 409 when restriction is on; results survive quiz deletion; archive/restore round trip.

### DB-06 Quiz delete destroys attempt history
- **Location:** `…\models\Quiz.java:146-148`, `…\services\implementation\QuizServiceImpl.java:39-42`
- **Problem:** deleting a quiz deletes every `quiz_results` row (cascade ALL).
- **Why it matters:** same data-loss class as DB-05 at quiz level; reporting and any payment/refund trail lose their anchor.
- **Fix:** soft-delete / archive quizzes; FK from attempts to quiz with `ON DELETE RESTRICT`.
- **Priority:** High · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** delete quiz with attempts is rejected; archived quiz still appears in history.

### DB-07 No transaction management
- **Location:** whole `services\implementation\` package (no `@Transactional` anywhere); `QuestionServiceImpl.java:25-29`; `QuizResultController.java:33-58`
- **Problem:** every repository call is its own transaction (Spring Data default). `addQuestion` saves the quiz counter and then the question in two commits; scoring reads in many separate calls. Services use `findById().isPresent()` then `findById().get()`, a double query.
- **Why it matters:** a failure between the two saves leaves the counter incremented with no question; concurrent adds lose updates (no `@Version`, no locking); a quiz edited mid-attempt can change scoring.
- **Fix:** `@Transactional` on service methods (read-only for queries), a single `findById().orElseThrow(...)`, optimistic locking (`@Version`) on quiz and question.
- **Priority:** High · **Complexity:** Small · **Evidence:** Confirmed (code read)
- **Tests:** simulate failure after the counter update and assert rollback; two-thread concurrent add test.

### DB-08 EAGER fetching across the whole graph
- **Location:** `…\models\Quiz.java:139,142,146`; `Question.java:99`; `QuizResult.java:177`; `User.java:251`
- **Problem:** loading one `Quiz` eagerly loads its category, **all questions and all results** (two EAGER collections on one entity). Loading any `QuizResult` loads its quiz and, through it, all of that quiz's questions and results.
- **Why it matters:** `GET /api/quiz/` (list) pulls every question and every result of every quiz into memory; with two EAGER collections Hibernate may issue many extra selects or a cartesian join; memory and latency grow with attempts. `@JsonIgnore` hides the data from JSON but not from the database load.
- **Fix:** make all associations `LAZY`; load with explicit `@EntityGraph`/DTO projections; never map `quiz -> results` collection (query by `quiz_id` instead).
- **Priority:** High · **Complexity:** Medium · **Evidence:** Confirmed (code read) for the mappings; the actual query count is Suspected (needs runtime, enable SQL log on a copy)
- **Tests:** Hibernate statistics assertion (max N queries for `GET /api/quiz/` with 50 quizzes x 20 questions); load test with 10k results.

### DB-09 No explicit indexes
- **Location:** all entities (no `@Index`)
- **Problem:** hot lookups have no purpose-built index: results by user (none at all), results by quiz and time, questions by quiz (auto FK index only), quizzes by category (auto FK index only), users by role.
- **Why it matters:** `GET /api/quizResult/?userId=` is a table scan that gets worse as attempts accumulate.
- **Fix:** see target indexes in section 4 (for example `(user_id, submitted_at DESC)`, `(quiz_id, submitted_at DESC)`); cursor pagination needs the sort column indexed.
- **Priority:** Medium · **Complexity:** Small · **Evidence:** Confirmed (code read)
- **Tests:** `EXPLAIN` checks in the migration dry run on a seeded 100k-row copy.

### DB-10 Almost every column is nullable; no length or value constraints
- **Location:** all entities (`@Column` without `nullable=false`)
- **Problem:** quiz title, question text, options, answer, username, password, and the FKs `question.quiz`, `quiz.category`, `result.quiz` may all be NULL. `answer` can hold any string, not just `option1..4`. No CHECK constraints.
- **Why it matters:** a question with no quiz or no answer is accepted (`question.getAnswer().equals(...)` in `QuizResultController.java:44` then throws NPE); a user with null username/password is storable; bad data cannot be repaired later without migrations.
- **Fix:** `nullable=false` plus Bean Validation on the inputs; CHECK (`correct_option BETWEEN 1 AND 4` or FK to option); NOT NULL on owning FKs. Add in migrations in two steps (clean data first, then constrain).
- **Priority:** Medium · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** persistence tests that each invalid row is rejected; data-quality query listing existing violations before the constraint migration.

### DB-11 Schema is generated by `ddl-auto=update`; no migrations
- **Location:** `src\main\resources\application.properties` (`spring.jpa.hibernate.ddl-auto = update`); `pom.xml` has no Flyway/Liquibase
- **Problem:** Hibernate mutates the live schema on every start; it never drops or retypes columns, has no history, and `createDatabaseIfNotExist=true` plus `root` makes a mis-pointed deploy create a fresh empty database silently.
- **Why it matters:** schema drift between environments, no rollback, no reviewable change; the target model (colleges, attempts, payments) cannot be introduced safely.
- **Fix:** Flyway plan in section 5.
- **Priority:** High · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** CI job that starts an empty MySQL, runs all migrations and then Hibernate `validate`; a second job that migrates a snapshot of the test environment.

### DB-12 Question model: options as columns, answer as a label string
- **Location:** `…\models\Question.java:84-97`
- **Problem:** exactly four options (`option1..4`) and the correct answer stored as the text `"optionN"`. No marks per question, no question type, no explanation, no ordering.
- **Why it matters:** cannot support more/fewer options, multi-select, true/false, shuffling, per-question marks, partial credit, or analytics per option. The answer key is duplicated knowledge between frontend and backend.
- **Fix:** `questions` + `question_options` tables (section 4); `is_correct` on the option.
- **Priority:** Medium · **Complexity:** Large (data migration plus API and UI) · **Evidence:** Confirmed (code read)
- **Tests:** migration test mapping each old row to 4 options and the right `is_correct`; scoring tests for single and multi correct.

### DB-13 Schema cannot support a quiz lifecycle
- **Location:** `QuizResult.java`, `Quiz.java`
- **Problem:** see assessment table below.
- **Why it matters:** this is the central blocker for the product direction.
- **Fix:** target schema in section 4.
- **Priority:** High · **Complexity:** Large · **Evidence:** Confirmed (code read)
- **Tests:** end-to-end attempt lifecycle tests once built (start, answer, submit, expire, retake limit).

| Lifecycle need | Supported today? | Gap |
|---|---|---|
| Attempt entity | No | A result row is created only at submit; no "in progress" state, so refresh/abandon is invisible |
| Per-answer records | No | Only the final total is stored; the chosen options are discarded after scoring |
| Timing (start, end, duration, server-enforced expiry) | No | One string timestamp at submit; the timer is client-only |
| Pass marks / grading | No | No `pass_marks`, `total_marks`, percentage, pass/fail flag |
| Marks per question | No | Hard-coded 5 in the controller; `totalMarks = n*10` computed but unused |
| Attempt limits / retakes | No | Unlimited duplicate rows (see API-14) |
| Ownership (who created a quiz) | No | No `owner_id` on quiz, question or category |
| Tenant (college/department) | No | No organisation key anywhere; every admin sees everything |
| Status workflow (draft, published, closed) | Partial | Only boolean `is_active`, not enforced anywhere |
| Payments | No | No tables |
| Audit (who/when) | No | No created/updated timestamps or users |

### DB-14 No ownership or tenant on any table
- **Location:** all entities
- **Problem:** no `owner_user_id`, `organisation_id`, `department_id`.
- **Why it matters:** the multi-tenant college target cannot isolate data; adding the column later without a default tenant needs a migration with a seeded "default organisation".
- **Fix:** add `organisation_id` NOT NULL to quizzes, categories, questions (or inherit via quiz), attempts; seed a default organisation in V2 and backfill. Enforce row filtering in a repository/service layer (every query takes the caller's organisation).
- **Priority:** High · **Complexity:** Large · **Evidence:** Confirmed (code read)
- **Tests:** cross-tenant read/write denial tests on every endpoint.

### DB-15 Role model is single-string and not multi-role friendly
- **Location:** `Role.java:201-203`, `User.java:251-259`, `QuizMasterBackendApplication.java:20-25`
- **Problem:** role PK is the name; join column is called `role_id` but holds a name; only USER and ADMIN exist; the seed runs `saveAll` on every start and rewrites role descriptions; there is no path to create the first ADMIN except by SQL.
- **Why it matters:** the target roles (student, public participant, creator, college admin, platform admin) need scope (an admin of which college?) which a plain name cannot express. Renaming a role is a PK change.
- **Fix:** `roles(id, code)` plus `user_roles(user_id, role_id, organisation_id NULL)`; seed through Flyway (idempotent), not an `ApplicationRunner`; add a documented bootstrap for the first platform admin (env-driven, one-time).
- **Priority:** Medium · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** a user with two roles in two organisations resolves the right authorities; seed is idempotent.

### DB-16 `is_active` Java/JSON naming mismatch on `Quiz`
- **Location:** `…\models\Quiz.java:133-134`; frontend sends `isActive` (`AdminAddQuiz.js:43`, `AdminUpdateQuiz.js:53`)
- **Problem:** the field is `iActive`; Lombok generates `isIActive()/setIActive()`, so Jackson's property is probably `iactive`, not `isActive`. A body field `isActive` is likely **ignored silently** (Spring Boot disables FAIL_ON_UNKNOWN_PROPERTIES), so the flag may always save as `false`.
- **Why it matters:** the admin "Active" toggle may not persist; the flag is also not enforced anywhere (see API-16).
- **Fix:** rename to `active` with `@Column(name="is_active")`; add a DTO; add a contract test.
- **Priority:** Medium · **Complexity:** Small · **Evidence:** Suspected (needs runtime: POST a quiz with `isActive:true` and read it back)
- **Tests:** API contract test posting `isActive:true` and asserting the stored/returned value.

### DB-17 Marks stored as `float`
- **Location:** `…\models\QuizResult.java:171-172`
- **Problem:** binary float for marks and totals.
- **Why it matters:** rounding artefacts (for example 0.1 steps, half marks) in totals and percentage comparisons against pass marks.
- **Fix:** `DECIMAL(7,2)`/`BigDecimal`.
- **Priority:** Low · **Complexity:** Small · **Evidence:** Confirmed (code read)
- **Tests:** summation test with fractional marks.

### DB-18 Hard deletes, no audit columns or timestamps
- **Location:** all entities
- **Problem:** no `created_at`, `updated_at`, `created_by`, `deleted_at`; deletes are physical.
- **Why it matters:** no way to answer "who changed this quiz after students attempted it"; no recovery from a mistaken delete (compounds DB-05/06).
- **Fix:** audit columns on every table; `deleted_at` on quizzes, questions, categories; consider a `quiz_version` so an attempt is graded against the questions as they were.
- **Priority:** Medium · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** audit fields populated on create/update; soft-deleted rows excluded from lists.

### DB-19 Connection and deployment settings
- **Location:** `application.properties`
- **Problem:** connects as `root`; password in the repository file; DB name `exam-portal` contains a hyphen (needs back-quoting in raw SQL); `createDatabaseIfNotExist=true`; `useSSL=false`; dialect `MySQL5InnoDBDialect` while the server version is unknown; no charset/collation set (emoji or Indic text in questions needs utf8mb4); no connection pool tuning.
- **Why it matters:** secret exposure, over-privileged account, wrong collation silently corrupts non-Latin text (relevant for Indian-language quizzes), unvalidated server version.
- **Fix:** environment variables or a secrets store; a dedicated least-privilege DB user (DML only, DDL via the Flyway user); `utf8mb4` / `utf8mb4_0900_ai_ci` explicitly in V1; check the dialect against the real server version (to be confirmed once MySQL is available).
- **Priority:** High · **Complexity:** Small · **Evidence:** Confirmed (code read); server version and charset Suspected (needs runtime)
- **Tests:** startup test with env-only config; `SHOW VARIABLES LIKE 'character_set%'` check in the dry run.

### DB-20 Username semantics and missing contact identity
- **Location:** `…\models\User.java:239`
- **Problem:** `username` unique but nullable; MySQL's default collation is case-insensitive so "Bob"/"bob" collide at the database yet `findByUsername` semantics depend on collation; no email column (needed for verification, receipts and recovery); phone not unique.
- **Why it matters:** account recovery, payments and organisation invites need a verified email.
- **Fix:** `email` (unique, NOT NULL for new accounts), `username` NOT NULL, normalise case at write time.
- **Priority:** Low · **Complexity:** Small · **Evidence:** Confirmed (code read); collation behaviour Suspected (needs runtime)
- **Tests:** duplicate-by-case registration rejected.

## 3. Transaction management summary

| Area | State | Risk |
|---|---|---|
| `@Transactional` | Not used anywhere in `…\services\implementation\` or controllers | Multi-step operations are not atomic (DB-07) |
| Read paths | Eager loading without a surrounding transaction; works only because Spring Boot's open-entity-manager-in-view is on by default | Lazy loading would break if it is disabled; DB-03 relies on it |
| Concurrency | No `@Version`, no unique "one attempt per user per quiz" rule | Lost updates; duplicate attempts |
| Isolation of scoring | Question set read many times during one submit | Mid-attempt edits change the score |

## 4. Recommended target schema (outline)

Conventions: `BIGINT` surrogate PKs (`id`), `utf8mb4`, `created_at/updated_at/created_by`, `deleted_at` where history matters, money as `DECIMAL(12,2)` plus ISO currency, all timestamps `DATETIME(3)` UTC. Every tenant-owned table carries `organisation_id`. InnoDB, FKs `ON DELETE RESTRICT` unless stated.

### 4.1 Identity and access

| Table | Key columns | Constraints and indexes |
|---|---|---|
| `users` | id, email, username, password_hash, first_name, last_name, phone, status (`ACTIVE`,`DISABLED`,`PENDING`), email_verified_at | UNIQUE(email), UNIQUE(username); status index |
| `roles` | id, code (`STUDENT`,`PUBLIC`,`CREATOR`,`COLLEGE_ADMIN`,`PLATFORM_ADMIN`), description | UNIQUE(code). Existing `USER` maps to `STUDENT`/`PUBLIC`, `ADMIN` to `PLATFORM_ADMIN` (migration keeps current behaviour) |
| `user_roles` | user_id, role_id, organisation_id NULL | PK(user_id, role_id, COALESCE(organisation_id,0)); FKs; INDEX(organisation_id, role_id) |

### 4.2 Organisation

| Table | Key columns | Constraints and indexes |
|---|---|---|
| `organisations` (college) | id, name, code, type (`COLLEGE`,`PUBLIC`), status | UNIQUE(code); seed row "Default" for legacy data |
| `departments` | id, organisation_id, name, code | UNIQUE(organisation_id, code) |
| `user_memberships` | user_id, organisation_id, department_id NULL, roll_no NULL, status | UNIQUE(user_id, organisation_id); INDEX(department_id) |

### 4.3 Content

| Table | Key columns | Constraints and indexes |
|---|---|---|
| `categories` | id, organisation_id NULL (global), title, description | UNIQUE(organisation_id, title) |
| `quizzes` | id, organisation_id, department_id NULL, category_id, owner_user_id, title, description, status (`DRAFT`,`PUBLISHED`,`CLOSED`,`ARCHIVED`), duration_seconds, total_marks, pass_marks, max_attempts, starts_at NULL, ends_at NULL, visibility (`ORG`,`PUBLIC`,`PAID`), price_amount NULL, version | CHECK(pass_marks <= total_marks); INDEX(organisation_id, status, id); INDEX(owner_user_id, id); INDEX(category_id) |
| `questions` | id, quiz_id, position, text, image_url, type (`SINGLE`,`MULTI`,`TF`), marks, explanation | UNIQUE(quiz_id, position); INDEX(quiz_id) |
| `question_options` | id, question_id, position, text, is_correct | UNIQUE(question_id, position); INDEX(question_id) |

`total_marks` is derived from the sum of question marks at publish time (and frozen with `version` so edits after publish create a new version, protecting attempts in flight).

### 4.4 Attempts and results

| Table | Key columns | Constraints and indexes |
|---|---|---|
| `quiz_attempts` | id, quiz_id, quiz_version, user_id, organisation_id, status (`IN_PROGRESS`,`SUBMITTED`,`EXPIRED`,`ABANDONED`), started_at, expires_at, submitted_at, attempt_no, idempotency_key | UNIQUE(quiz_id, user_id, attempt_no); UNIQUE(user_id, idempotency_key); INDEX(user_id, submitted_at DESC, id DESC); INDEX(quiz_id, submitted_at DESC, id DESC) (supports cursor pagination) |
| `attempt_answers` | id, attempt_id, question_id, selected_option_id NULL, is_correct, marks_awarded, answered_at | UNIQUE(attempt_id, question_id); INDEX(question_id) |
| `quiz_results` (kept as summary) | attempt_id (PK/FK), total_marks, obtained_marks, percentage, passed, graded_at | one row per attempt; INDEX(passed) |

Legacy `quiz_results` rows migrate into `quiz_attempts` (status `SUBMITTED`, `attempt_no` sequential per user and quiz, answers unknown) plus a summary row; the old table is renamed `legacy_quiz_results` and kept for one release.

### 4.5 Payment basics

| Table | Key columns | Constraints and indexes |
|---|---|---|
| `orders` | id, user_id, organisation_id NULL, status (`CREATED`,`PAID`,`FAILED`,`REFUNDED`), amount, currency, created_at | INDEX(user_id, id DESC) |
| `order_items` | id, order_id, quiz_id, amount | UNIQUE(order_id, quiz_id) |
| `payments` | id, order_id, provider, provider_ref, status, amount, currency, raw_event_id | UNIQUE(provider, provider_ref) (idempotent webhooks) |
| `quiz_entitlements` | id, user_id, quiz_id, source_order_id NULL, granted_at, expires_at NULL | UNIQUE(user_id, quiz_id); checked at attempt start |

Card data is never stored; only the provider reference.

### 4.6 State machines (org rule: model every workflow as a state machine)

| Entity | States | Allowed transitions (who) |
|---|---|---|
| Quiz | DRAFT, PUBLISHED, CLOSED, ARCHIVED | DRAFT to PUBLISHED (owner/college admin); PUBLISHED to CLOSED (owner/admin or scheduler); CLOSED to PUBLISHED (admin); any to ARCHIVED (owner/admin) |
| Attempt | IN_PROGRESS, SUBMITTED, EXPIRED, ABANDONED | start creates IN_PROGRESS (student); to SUBMITTED (student, before `expires_at`); to EXPIRED (system); to ABANDONED (system after grace) |
| Order | CREATED, PAID, FAILED, REFUNDED | CREATED to PAID/FAILED (payment webhook); PAID to REFUNDED (platform admin) |

## 5. Flyway plan

| Step | Action | Safeguard |
|---|---|---|
| 0 | Take a full logical backup (`mysqldump --single-transaction`) of every environment; restore it once on a scratch server to prove the backup works | Tell the product owner first (org rule); never run on `main`/production without approval |
| 1 | Add `flyway-core` and `flyway-mysql` (version matched to Spring Boot 2.7.3, and to the MySQL server version once known) | Dependency change only |
| 2 | Produce `V1__baseline.sql`: the DDL of the **current** schema, taken from `SHOW CREATE TABLE` on the **test** environment (not from entities, since the live DDL is the truth), with utf8mb4 stated | Compare to a schema generated by Hibernate from a clean DB; differences are reviewed, not hidden |
| 3 | Set `spring.flyway.baseline-on-migrate=true` and `spring.flyway.baseline-version=1` for existing databases; empty databases run V1 normally | Existing data untouched; Flyway only records version 1 |
| 4 | Switch `spring.jpa.hibernate.ddl-auto=validate` (never `update`) | Startup fails on any entity/schema mismatch, so drift is caught early |
| 5 | Dry run: apply V1 and then each new migration on a restored copy of the test database; run the full test suite and `EXPLAIN` checks | Pipeline job; results recorded in the worklog |
| 6 | New migrations: `V2__identity_org.sql` (organisations, default org, role tables, backfill), `V3__content_ownership.sql` (owner and org columns, nullable then backfilled then NOT NULL), `V4__attempts.sql`, `V5__question_options.sql`, `V6__payments.sql`. Separate **expand** (add) and **contract** (drop/rename) steps by at least one release | Backward-compatible with the running code at each step |
| 7 | **Never edit an applied migration.** Fixes ship as a new version. Enable `validateOnMigrate=true` so a changed checksum fails the pipeline | Rule enforced by Flyway checksums |
| 8 | Data migrations (legacy results to attempts, option columns to rows) are idempotent, run in batches, and log row counts before and after | Count reconciliation in the dry run |
| 9 | Separate DB users: migration user (DDL) and application user (DML only); credentials from environment/secrets store, never in the repository | Addresses DB-19 |
| 10 | Rollback policy: forward-fix; destructive steps only after a verified backup; keep legacy tables for one release | Documented in the runbook |

## 6. Findings summary

| ID | Title | Priority | Complexity | Evidence |
|---|---|---|---|---|
| DB-01 | `quiz_results.user_id` without FK or index | High | Medium | Confirmed |
| DB-02 | `attempt_datetime` is a String | Medium | Small | Confirmed |
| DB-03 | `user_role` cascade ALL onto roles | High | Small | Confirmed (failure mode Suspected) |
| DB-04 | `num_of_questions` counter drift | Medium | Small | Confirmed |
| DB-05 | Category delete cascades to quizzes, questions, results | Critical | Medium | Confirmed |
| DB-06 | Quiz delete destroys attempt history | High | Medium | Confirmed |
| DB-07 | No transaction management, no locking | High | Small | Confirmed |
| DB-08 | EAGER fetching across the graph | High | Medium | Confirmed (query count Suspected) |
| DB-09 | No explicit indexes | Medium | Small | Confirmed |
| DB-10 | Nullable columns, no constraints | Medium | Medium | Confirmed |
| DB-11 | `ddl-auto=update`, no migrations | High | Medium | Confirmed |
| DB-12 | Options as columns, answer as label | Medium | Large | Confirmed |
| DB-13 | No lifecycle support (attempt, answers, timing, pass marks) | High | Large | Confirmed |
| DB-14 | No ownership or tenant | High | Large | Confirmed |
| DB-15 | Single-string role model, seeding on every start | Medium | Medium | Confirmed |
| DB-16 | `iActive` / `isActive` naming mismatch | Medium | Small | Suspected (needs runtime) |
| DB-17 | Marks as `float` | Low | Small | Confirmed |
| DB-18 | Hard deletes, no audit columns | Medium | Medium | Confirmed |
| DB-19 | root user, secrets in file, charset and dialect unknown | High | Small | Confirmed (charset Suspected) |
| DB-20 | Username semantics, no email | Low | Small | Confirmed (collation Suspected) |

Counts: Critical 1, High 9, Medium 8, Low 2 (total 20 for the database). Not verified at runtime: everything marked Suspected, and the inferred DDL itself.
