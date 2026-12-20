# Quiz Master: performance report (Phase 14d)

Date: 2026-12-20. Machine: a 4-core / 8-thread laptop (Intel i7-8665U, 16 GB, SATA SSD) running the app, PostgreSQL 18 and k6 together, so
every number below is **pessimistic and noisy** compared with a real server. The numbers are for comparison before and after, not for capacity planning.

## 1. What was measured and how

* **Data:** a scratch schema `perf` in the development database (the `public` and `it_test` schemas were never touched). Seed script:
  `quiz-master-backend/perf/seed.sql` (repeatable, refuses to run in any other schema). Size: 20,000 students, 200,000 attempts,
  1,972,622 answers, 163,567 old-style results, 100,000 e-mails, 100,000 audit rows, 20,000 payments, 10,000 learning items,
  150 colleges, 300 creators; database 1.3 GB (the PostgreSQL buffer cache is 128 MB, so many reads come from the operating system cache or disk).
* **Plans:** `EXPLAIN (ANALYZE, BUFFERS)` of every statement the server ran while every role used every read screen
  (`perf/endpoint-timing.mjs` drives the screens; `perf/explain-from-log.mjs` explains every distinct SELECT it logged, JdbcTemplate and Hibernate).
* **Queries per request:** a counting data source in the integration tests (see section 4).
* **Load:** k6 (`perf/k6/exam-load.js`) against the app on port 8099 with scheduling off.

## 2. Slow queries found and fixed

Endpoint times are the median of 3 to 5 runs of the whole request (login excluded), single user, warm; "before" is the code and indexes of
Phase 13, "after" is this phase.

| Screen (role) | Before | After | Cause and fix |
|---|---:|---:|---|
| Report: student history (platform admin) | 2149 ms | 17 ms | The page grouped all 200,000 attempts, then kept the first 50 groups. Now the 50 student ids of the page are found first (an ordered, early-stopping query), then only their attempts are added up. |
| Report: results by department (platform admin) | 1726 ms | 194 ms | Same cause. The keys are found department by department, stopping after the first 50 that have attempts. |
| Report: results by teacher (platform admin) | 979 ms | 217 to 293 ms | Same cause. The keys come from the 2,000 quizzes (one probe each) instead of from 200,000 attempts. |
| Report: results by quiz (college admin) | 487 ms | 35 to 45 ms | Same cause (keys picked first, from the attempts of that college only). |
| Report: results by department, by teacher (college admin) | 92 / 30 ms | 52 / 30 ms | Same code path; already small. |
| Dashboard: platform (platform admin, refresh) | 1103 ms | 266 to 341 ms | Six statements each read the whole 30-day window of attempts (150 to 215 ms each). New covering index `idx_quiz_attempt_finished_cover`: index-only scans (63, 30, 30 ms). The result is also cached for 5 minutes. |
| Admin e-mail list, search box | 476 ms | 20 ms | `lower(to_address) like '%x%'` read all 100,000 rows. Trigram indexes (pg_trgm) on to_address and subject. A search with no match went from 194 ms to 0.08 ms in the database. |
| Admin users list, search box | 85 ms | 23 ms | Trigram indexes on username, e-mail, first and last name. |
| Admin students and teachers list, search box | 107 ms | 65 ms endpoint, 57 ms to 17 ms in the database | The four conditions ORed over two tables could use no index. Now two sets are joined by `union`, each with its own trigram index. |
| Report pickers (student/teacher lookups) | 44 ms | 37 ms | Trigram indexes on the name expression and registration number. |
| Student exam list | 104 ms | 78 ms | One query per quiz to load its category (N+1). Now batched, see section 4. |

Everything else measured (about 90 endpoints over six roles, including public explore and home, the learning feed, the live monitor,
attempt lists and every other dashboard) was below 120 ms with no sequential scan on a big table and needed no change; the full list is
reproducible with `node perf/endpoint-timing.mjs`.

### Before and after plans (database time only)

| Statement | Before | After |
|---|---|---|
| E-mail search (no match), `email_outbox` 100,000 rows | Index scan of the primary key backwards, filter on every row: 194 ms. With a match: Parallel Seq Scan, 153 ms. | `Bitmap Index Scan on ix_email_outbox_to_trgm` + `..._subject_trgm`: 0.08 ms. With a match: 2.6 ms (the first rows in key order are found at once). |
| Dashboard totals, 30 days | Seq Scan on `quiz_attempt` (214 ms) | Parallel Index Only Scan on `idx_quiz_attempt_finished_cover` (63 ms) |
| Dashboard top colleges (30 days) | Seq Scan on `quiz_attempt` + hash joins (180 ms) | Index Only Scan, hash join of the 51 colleges (30 ms) |
| Report student history, first page, platform | Seq Scan of attempts, sort of 200,000 rows by user, GroupAggregate (1785 ms) | Key page (index scan of attempts in user order, 51 distinct ids) then 51 index probes (a few ms) |
| Report results by teacher, first page, platform | GroupAggregate over a 160,000-row sort (1598 ms) | `select q.created_by from quizzes q where exists (select 1 from quiz_attempt ...)`: 26 ms for the keys, then only the 51 teachers' attempts (about 390 ms in the worst plan, 217 ms typical) |
| Admin students search | Seq Scan on `membership` and `users`, 47 to 57 ms | `Bitmap Index Scan` on four trigram indexes joined by union, 17 ms |

Not changed on purpose: the other tables are small (quizzes 2,000 rows; learning items 10,000; categories, departments) where a sequential
scan takes less than 5 ms and an extra index would only slow writes. `quiz_attempt` already has about 14 indexes, so the only one added is partial
(finished attempts only) and is written once, at submit; starting an attempt and saving answers do not touch it.

## 3. Migration V19 (`V19__performance_indexes.sql`)

Applied to the schemas `perf` and `it_test` only (it is applied to `public` by Flyway the first time the app starts there; **nothing was
applied to `public` in this phase**). Contents:

* `CREATE SCHEMA IF NOT EXISTS ext; CREATE EXTENSION IF NOT EXISTS pg_trgm SCHEMA ext;` The extension lives in its own schema so that
  dropping the application schema (as the integration tests do) does not drop it. `pg_trgm` is a trusted extension in PostgreSQL 13 and later,
  so the database owner can create it without being a superuser.
* GIN trigram indexes (`ext.gin_trgm_ops`): `email_outbox` (`lower(to_address)`, `lower(subject)`); `users` (`lower(username)`, `lower(email)`,
  the name expression `lower(coalesce(first_name,'') || ' ' || coalesce(last_name,''))`, `lower(first_name)`, `lower(last_name)`);
  `membership` (`lower(registration_no)`).
* `idx_quiz_attempt_finished_cover` on `quiz_attempt (started_at) INCLUDE (quiz_id, organisation_id, status, percentage, score, max_score, passed) WHERE status <> 'IN_PROGRESS'` (14 MB on 200,000 attempts).

All statements use `IF NOT EXISTS`. A migration that is already applied is never edited.

## 4. N+1 review and query counts

Hibernate showed one `select ... from categories where cat_id=?` per quiz on the student exam list (20 quizzes: 20 extra queries) and the same
pattern wherever an eager link is loaded for a list. Fix: `spring.jpa.properties.hibernate.default_batch_fetch_size=50` (one setting, applies
to every list and every screen, web and mobile alike).

Test: `QueryCountIntegrationTest` (6 tests, real database) counts every statement prepared on the request thread:

| Check | Result |
|---|---|
| Student exam list with 2 quizzes vs 10 quizzes in 10 categories | equal (9 statements; without batching 52 for 2 quizzes and 55 for 10) |
| Student attempt list with 1 vs 5 attempts | equal |
| Admin user, e-mail and organisation lists, empty vs 6 more students | equal |
| Report first page, results by quiz, 1 vs 5 quizzes | equal; 10 report types each at most 3 statements (budget 5) |
| Start attempt (new) | 12 statements (budget 15) |
| Save one answer | 4 statements (budget 6) |
| Submit | 13 statements (budget 16) |
| Result card | 7 statements (budget 9) |
| Submit of a 5-question vs a 20-question attempt | equal (the marking is batched) |

The list test was checked to fail when the fix is switched off: with `default_batch_fetch_size=1` the count is 52 statements for 2 quizzes and 55 for
10 quizzes, so the equality assertion fails; with the fix both are 9.

## 5. Load test (k6, `perf/k6/exam-load.js`)

Each student: sign in (before the clock starts), open the exam list, start, save one answer every ~3 s for 20 questions (and one batch of
integrity events), submit, open the result card. 30 s ramp, 60 s hold; the 500-student runs complete about 970 attempts. Thresholds: p95 save
< 300 ms, p95 submit < 1 s, failed requests < 1 %. Nothing failed (0 % errors, 100 % checks) in any run below.

### Default configuration (every save fully durable)

| Run | p95 save | p95 submit | p95 start | Errors | Result |
|---|---:|---:|---:|---:|---|
| 50 students | 516 ms | 30 ms | 677 ms | 0 % | save threshold missed (4 of 5 runs of this kind: 516 to 618 ms; 1 run 266 ms) |
| 500 students | 17 ms (run 1), 56 ms (run 2) | 25 / 34 ms | 42 / 20 ms | 0 % | pass |
| 500 students, time-up storm (all submit at the same moment) | 25 ms | 1.0 s | 449 ms | 0 % | submit threshold missed by a hair |

### Load-test profile (`EXAM_AUTOSAVE_ASYNC_COMMIT=true`, `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=20`)

| Run | p95 save | p95 submit | p95 start | Errors | Result |
|---|---:|---:|---:|---:|---|
| 50 students | 12 ms | 35 ms | 53 ms | 0 % | pass |
| 500 students | 9 ms | 23 ms | 84 ms | 0 % | pass |
| 500 students, time-up storm | 9 ms | 572 ms | 139 ms | 0 % | pass |

### What the slow runs were

The misses were not in the code that runs: the per-request work is small (4 statements per save, section 4). Samples of `pg_stat_activity`
during a slow run showed the sessions waiting almost only on `WALWrite` at COMMIT (the flush of the transaction log to disk), and the access log
showed whole seconds in which every save was slow at once, i.e. a stall shared by all requests, not a slow query. `pgbench` of a one-row insert
on the same disk runs at 17,000 commits per second when nothing else uses the disk, so the stalls come from the disk being shared with other
programs on the laptop (disk busy time of 200 to 400 % was observed while k6 ran). The same 50-student run with the log flush taken out of
the save (the profile) stayed at 10 to 16 ms p95 in six consecutive runs. It also explains why the heavier 500-student run sometimes passes while the
50-student run fails: it depends on what else the disk is doing, not on the number of students.

### Tuning added (all off or unchanged by default)

* `app.exam.autosave-async-commit` (env `EXAM_AUTOSAVE_ASYNC_COMMIT`, default **false**): answer saves run `SET LOCAL synchronous_commit = off`.
  The database still commits in order; only after a crash of the database server itself could the last fraction of a second of answer saves be
  missing, and the browser saves on every change and re-sends after a gap. Submit and every other write stay durable. Use it where the disk is
  slow or shared (this laptop) or when you want headroom for a time-up storm.
* `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=20` (default pool of 10 is unchanged): lets more of the 500 simultaneous submits run at once.
* Not needed: Tomcat thread count (default 200) never limited anything.

## 6. Things not fixed, and why

* Report "results by teacher" for the platform administrator still takes about 0.2 to 0.3 s (0.8 s cold) because it really adds up the
  attempts of its 51 teachers (about 30,000 rows). It is a first page of a report, not an exam path. Caching the report page would change what the
  user sees; I did not do that.
* The platform dashboard takes 0.27 to 0.34 s on refresh (six aggregate statements, now index-only); it is cached for 5 minutes (`refresh=true` is limited to 12 a minute per person).
* On the default configuration, a disk that stalls for 300 to 600 ms makes a save or a start take that long. That is the machine; section 5
  shows the profile that removes it.
* `public` was not touched: V19 has not been applied to the development schema; Flyway applies it on the next normal start of the app.

## 7. How to repeat

See `quiz-master-backend/perf/README.md` (seed, run the server on port 8099 with the `perf` schema, k6 commands, the profile, the plan tools).
The `perf` schema was left in place after this phase for re-runs.
