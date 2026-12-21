# Phase 14 spec: Security, integration and performance testing (frozen 2026-12-20, workload 20261220-0001)

Never remove existing behaviour; new restrictions are admin settings defaulting to current behaviour. Dates YYYY-MM-DD. Cursor pagination. RBAC + tenant isolation on every API/screen. Never edit an applied migration (V1–V18).

## Owner decisions
- **Fix everything found** (all severities) in this phase; nothing carried forward unless it needs an owner action (keys, credentials, hosting).
- **Playwright** E2E suite (~10 journeys) runs locally against dev; pipeline wiring in Phase 15.
- **k6** load test, target **500 concurrent students** on autosave + submit. Owner installs k6 (`winget install k6`).
- Downloads approved: Playwright Chromium, Noto Sans font (OFL), dependency vulnerability data (OWASP dependency-check, or npm audit + OSV-Scanner if NVD is impractical).
- Close leftovers: email queued after commit; Unicode PDF font; report filter pickers + filters in the URL; index review with EXPLAIN.

## Coverage rows pulled in
Testing strategy (unit/slice/integration/E2E/security/performance), SECURITY_AUDIT SEC-01..SEC-21 re-check and target controls, gaps: Phase 9 (PDF fonts for non-Latin names), Phase 10 (queue-after-commit), Phase 13 (non-Latin PDF exports, bookmarkable filters, ID boxes → pickers, EXPLAIN on new indexes). Phase 13 "export-ready email cannot be switched off" stays as designed (critical notice) unless the matrix shows a defect.

## 14b Security (backend)
1. **Access matrix test**: enumerate every mapped endpoint (from `RequestMappingHandlerMapping`) and assert each has an explicit expectation for anonymous, USER/student, teacher, college admin, creator, platform admin — allowed, 401, 403 or 404. A new endpoint without an entry fails the build.
2. **Tenant/ownership (IDOR)**: college A vs college B, student A vs student B, creator A vs creator B on attempts, results, certificates, payments, refunds, exports, learning items, media, members, imports, reports.
3. **Must-have regression cases** (TESTING_STRATEGY 1–8), adapted to PostgreSQL; payment case uses DEMO + Stripe webhook signature tests with a fake secret.
4. **SEC-01..21 re-check**: one test or documented evidence per finding (`docs/quiz-master-audit/SECURITY_RECHECK.md` with status per ID). SEC-01 git history rotation stays an owner action.
5. Extra checks: mass assignment on every request DTO, file upload magic bytes/size/path traversal, HTML sanitising (learning, templates), open redirects (`returnTo`), security headers (CSP, X-Content-Type-Options, frame-ancestors, Referrer-Policy), error bodies leak no stack traces, JWT tampering/expiry/alg=none, rate limits on login/register/forgot/contact/verify.
6. **Dependency scan** backend (OWASP dependency-check or OSV-Scanner) and frontend (`npm audit --omit=dev`); upgrade or justify every High/Critical; report saved in `docs/quiz-master-audit/DEPENDENCY_SCAN.md`.
7. Fix every finding with a test.

## 14c Backend leftovers
- **Email after commit**: `EmailService.queue` inside a transaction registers an after-commit hook (`TransactionSynchronization`); rollback → no email row. Outside a transaction behaves as today. Tests for both.
- **Unicode PDF font**: embed Noto Sans (regular + bold, OFL licence file committed) for result card, certificate, report card and report exports; Devanagari (Hindi) and other non-Latin names render. Test extracts text with pdfbox and asserts the name round-trips.
- **Filter lookups**: `GET /api/reports/lookups/{organisations|departments|teachers|quizzes|students}?q=&cursor=` scoped exactly like the reports (caller sees only what they may filter by), min 2 chars for people search, limit 20, cursor paged. Tenant tests.

## 14d Performance
- Seed script (Java test-scope or SQL) building a large data set in a scratch schema `perf` (e.g. 50 colleges, 20k users, 2k quizzes, 200k attempts, 2M answers, 100k emails): never in `public`.
- EXPLAIN (ANALYZE) on dashboard, report, attempt, autosave, submit, result and public explore queries; fix seq scans on large tables with indexes in **V19** (only if needed); record plans before/after in `docs/quiz-master-audit/PERFORMANCE_REPORT.md`.
- N+1 review with Hibernate statistics on key endpoints (list pages, exam, results); fix with fetch joins/projections; tests assert query counts on the hot paths.
- k6 scripts in `quiz-master-backend/perf/` (README with how to run): log in N students, start attempt, autosave every few seconds, submit; thresholds p95 autosave < 300 ms, p95 submit < 1 s, error rate < 1% at 500 VUs. Run by lead in 14f against a local server on the `perf` schema.
- Connection pool and thread settings tuned only through config with defaults kept.

## 14e Frontend
- Report filters: pick lists with search (lookups API) for college, department, teacher, quiz, student; filters kept in the URL query (bookmarkable, back button works); existing number boxes removed only after pickers work.
- Playwright (`quiz-master-frontend/e2e/`, `npm run e2e`): login per role; student takes quiz with each question type and sees result card; auto-submit at time-up (short test quiz); teacher marks a descriptive answer and publishes; college admin adds a member; creator publishes a public quiz; visitor opens landing page and signs up; demo payment + refund; report export (CSV) and background export appears in My exports; learning item submit → admin approve → public page; admin platform role change with safeguard; 375 px run for 3 journeys. Uses its own seeded accounts (created by a setup step through the API on dev), never real credentials in the repo.

## 14f Lead checks
Backup + V19 dry run (if V19), apply to dev; run k6 (perf schema) and Playwright (dev); browser check of pickers and a Hindi-name PDF; update roadmap, PROGRESS, coverage, worklog, daily log; merge to devp.

## Tests baseline
Backend 569, frontend 396. All must stay green; new tests per item above.
