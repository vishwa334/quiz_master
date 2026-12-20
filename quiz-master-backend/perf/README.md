# Performance tooling (Phase 14d)

Everything here runs against a **scratch schema called `perf`** in the same PostgreSQL database as development. It never reads or writes the
`public` schema (development data) or `it_test` (integration tests). The seed script refuses to run in any other schema.

| File | What it does |
|---|---|
| `seed.sql` | Builds the large data set in schema `perf` (about 20,000 students, 200,000 attempts, about 2 million answers, 100,000 e-mails). Safe to run twice: the second run does nothing. |
| `k6/exam-load.js` | The exam load test: students sign in, start an attempt, save an answer every few seconds, and submit. |
| `endpoint-timing.mjs` | Times every read endpoint of every role (median and slowest of N runs). |
| `explain-from-log.mjs` | Runs `EXPLAIN (ANALYZE, BUFFERS)` for every distinct SELECT the server logged and lists the slowest first. |

Results and the before/after plans are in `docs/quiz-master-audit/PERFORMANCE_REPORT.md`.

## Test accounts (test data only)

Every seeded account has the same documented **test** password `PerfTest-2026!` (a bcrypt hash of it is inside `seed.sql`). The accounts exist
only in the `perf` schema. Nothing here is a real credential. The platform administrator used by `endpoint-timing.mjs` is read from the
environment (`ADMIN_USERNAME`, `ADMIN_PASSWORD`); it is never written to a file.

| Role | Usernames |
|---|---|
| Load-test students (500) | `perf_load_0001` ... `perf_load_0500`, members of college 151, departments 1401 to 1405 |
| College administrators | `perf_admin_CC_N` |
| Teachers | `perf_teacher_CC_N` |
| Creators | `perf_creator_NNN` |
| Students | `perf_stu_CC_SSS` |

Load quizzes (college 151, no attempt limit, so every run adds new attempts): `90001` (20 single-choice questions, publishes at once), `90002`
(adds one written question), `90003` (shuffled).

## One-time setup

You need PostgreSQL (the same server and database the app uses), k6 (`winget install k6` or https://k6.io), and the `.env` of the backend.

```bash
cd quiz-master-backend
set -a && . <(grep -E '^[A-Z_]+=' .env | sed 's/\r$//') && set +a      # DB_URL, DB_USERNAME, DB_PASSWORD ...
export PGPASSWORD="$DB_PASSWORD"

# 1. create the empty schema (once)
psql -h localhost -U "$DB_USERNAME" -d quizmaster -c "CREATE SCHEMA IF NOT EXISTS perf"

# 2. let the app create its tables in it (Flyway runs on start) - see "Run the server" below, then stop it again
# 3. seed (about 3 minutes; prints "Already seeded" when there is nothing to do)
PGOPTIONS="-c search_path=perf" psql -h localhost -U "$DB_USERNAME" -d quizmaster -f perf/seed.sql
```

To start over: `DROP SCHEMA perf CASCADE;` and repeat the steps above.

## Run the server on the perf schema

Port **8099** (never 8081 or 3000, those belong to development). Scheduled jobs are switched off so that nothing else writes while you measure.

```bash
cd quiz-master-backend
./mvnw -q -DskipTests package
set -a && . <(grep -E '^[A-Z_]+=' .env | sed 's/\r$//') && set +a
export DB_URL="jdbc:postgresql://localhost:5432/quizmaster?currentSchema=perf" \
       SPRING_FLYWAY_SCHEMAS=perf SPRING_FLYWAY_DEFAULT_SCHEMA=perf \
       APP_SCHEDULING_ENABLED=false SERVER_PORT=8099
java -jar target/quiz-master-backend-0.0.1-SNAPSHOT.jar
```

No rate limit has to be loosened: only **failed** sign-ins are rate limited, and the load test signs in with the right password.

Stop it by process id when done (do not leave it running): `netstat -ano | grep ':8099 ' | grep LISTENING`, then `taskkill //PID <pid> //F`.

## Run the load test

```bash
cd quiz-master-backend
k6 run -e VUS=50  perf/k6/exam-load.js        # 50 students
k6 run -e VUS=500 perf/k6/exam-load.js        # 500 students
k6 run -e VUS=500 -e STORM=1 perf/k6/exam-load.js   # time-up storm: all 500 submit at the same moment
```

On Windows without k6 on the PATH: `"/c/Program Files/k6/k6.exe" run ...`.

Settings (`-e NAME=value`): `BASE_URL` (default `http://localhost:8099`), `VUS` (1 to 500), `QUIZ_ID` (default 90001), `RAMP_S` (30), `HOLD_S` (60),
`SAVE_EVERY_S` (3), `STORM` (0 or 1), `PERF_PASSWORD` (the test password above).

What one student does: sign in (once, before the clock starts) -> open the exam list -> start the attempt -> save one answer every ~3 seconds
for all 20 questions (plus one batch of integrity events) -> submit -> open the result card. One attempt therefore lasts about a minute.

Pass or fail (the Phase 14 numbers, set as k6 thresholds): **p95 of answer saves < 300 ms, p95 of submits < 1 s, failed requests < 1 %**. k6 exits
with a non-zero code and prints `thresholds ... have been crossed` when one is missed.

Every run creates new attempts for the same 500 students (the load quizzes have no attempt limit). That is fine for repeated runs; reseed
(drop the schema) if you want the numbers of a fresh database.

### Load-test profile (optional)

Saving an answer is one small write and one commit. The commit waits for the database to flush its log to disk, which is the slowest step on a
slow or busy disk (a laptop SSD shared with other programs showed stalls of 300 to 600 ms). The setting below lets **answer saves only** return
before that flush. Submitting and every other write stay fully durable. The default is off; production behaviour is unchanged unless you set it.

```bash
export EXAM_AUTOSAVE_ASYNC_COMMIT=true                  # app.exam.autosave-async-commit (answer saves only)
export SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=20    # database connections (default 10): more of the 500 simultaneous submits run at once
```

After a crash of the database server itself (not of the app), the last fraction of a second of saved answers could be missing; the browser
saves on every change and re-sends everything after a gap.

## Look at the plans

```bash
# 1. start the server with statement logging (JVM flags, not environment variables)
java -Dlogging.level.org.hibernate.SQL=DEBUG -Dlogging.level.org.hibernate.orm.jdbc.bind=TRACE \
     -Dlogging.level.org.springframework.jdbc.core=TRACE -jar target/quiz-master-backend-0.0.1-SNAPSHOT.jar > app.log
# 2. use it
ADMIN_USERNAME=... ADMIN_PASSWORD=... node perf/endpoint-timing.mjs 3
# 3. explain every distinct SELECT it ran, slowest first
PGPASSWORD="$DB_PASSWORD" node perf/explain-from-log.mjs app.log plans.txt
```
