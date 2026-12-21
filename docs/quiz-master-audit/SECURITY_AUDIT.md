# Quiz Master: Security Audit

Workload 20261218-0001 · 2026-12-18 · Opus 5.5 / low. C = confirmed by code reading; S = needs runtime proof (app not run: MySQL unavailable).

## Immediate actions for the owner (cannot be fixed in code alone)

1. **Rotate the MySQL root password**: it is in `application.properties` in git history on GitHub. Removing it from the file does not remove it from history.
2. After the JWT key is moved to an environment variable, every issued token becomes invalid (intended).

## Findings

| ID | Topic | Location | Finding | Exploit scenario | Fix | Pri | Ver |
|---|---|---|---|---|---|---|---|
| SEC-01 | Secrets | `application.properties` | DB root password committed | Anyone with repo access gets DB root | Env vars, rotate, non-root DB user | Critical | C |
| SEC-02 | JWT validation | `JwtUtil.java:57` | HS256 key = short constant in source | Forge `sub=<admin username>` → full admin | 256-bit env secret, jjwt 0.12, issuer/audience claims | Critical | C |
| SEC-03 | Answer key | `QuestionController.java:212`, `Question.answer` | Students receive `answer` via `GET /api/question/?quizId=` and `/api/question/{id}` and `/api/question/` (all questions of all quizzes) | Open DevTools → all answers | Student DTO without answer; answers only after submission + publication | Critical | C |
| SEC-04 | IDOR | `QuizResultController.java:283,310` | `userId` from query string | Read any student's results; submit under their name | Principal from SecurityContext | Critical | C |
| SEC-05 | Mass assignment | `AuthController.register(@RequestBody User)` | `userId`/`active` accepted; JPA `save` merges existing id | Overwrite admin's username/password via register → login as admin | RegisterRequest DTO | Critical | S (strong) |
| SEC-06 | Sensitive data | `LoginResponse(User)`, register response | BCrypt hash returned; stored in localStorage | Offline cracking | UserResponse DTO | High | C |
| SEC-07 | Result manipulation | `QuizResultController` | Answers map accepts any question id; unlimited submits; no attempt binding | Submit answers for questions already known; resubmit until full marks; inflate score | Attempt-bound scoring (BUG-07/08) | High | C |
| SEC-08 | Timer | client only | No server start/deadline | Submit after time, or never start timer | Server deadline + grace | High | C |
| SEC-09 | Unpublished access | `QuizController` GET | Inactive quizzes and their questions readable by USER | Preview exams before release | Status filter + ownership | High | C |
| SEC-10 | Broken access control (FE) | `App.js` | No role guards | Admin UI visible to students (API blocks writes) | ProtectedRoute | Medium | C |
| SEC-11 | CORS | `@CrossOrigin` on every controller | All origins allowed | Third-party site uses a stolen token from browser | Central allow-list from env | Medium | C |
| SEC-12 | CSRF | `csrf().disable()` | Acceptable: bearer token in header, no cookies | — | Keep disabled while no cookie auth; revisit if cookies used | Info | C |
| SEC-13 | XSS / token storage | `localStorage` JWT + user | Any XSS steals tokens. React escapes output; no `dangerouslySetInnerHTML` found | — | Short-lived access token; httpOnly refresh cookie later; CSP header | Medium | C |
| SEC-14 | SQL injection | repositories | Only derived queries; no string SQL | — | None needed; keep | Info | C |
| SEC-15 | Rate limiting / brute force | `/api/login`, `/api/register` | None | Password guessing, account spam | Bucket4j/filter per IP+username; lockout | High | C |
| SEC-16 | Password policy | Register | No length/complexity; no confirm check server-side | Weak passwords | Validation | Medium | C |
| SEC-17 | Error leakage | default Spring error page | Exception messages returned as 500 | Info disclosure | Global handler, generic messages | Medium | S |
| SEC-18 | Actuator | pom | Present but `denyAll` covers it | — | Expose `health` only, separately secured | Low | C |
| SEC-19 | Dependencies | Spring Boot 2.7.3, jjwt 0.9.1, axios 0.27 | Outdated; known CVEs in this Spring line | — | Upgrade (Phase 1) | High | S (CVE scan not run) |
| SEC-20 | Logging | `System.out`, `console.log` of user objects | User data in browser console | — | Remove | Low | C |
| SEC-21 | Duplicate attempts | — | No attempt entity | Unlimited attempts | Attempt limits | High | C |

Counts: Critical 5 · High 7 · Medium 5 · Low 2 · Info 2.

## Target controls (apply in every later phase)

- Every endpoint: authenticated principal → role check (`@PreAuthorize`) → ownership/tenant check in service.
- Students never receive `answer`, `isCorrect` or `explanation` before their attempt is SUBMITTED and results are PUBLISHED.
- Scoring only on the server from stored attempt answers.
- Payments: trust only verified gateway signature + server-side fetch; webhook signature check; idempotency keys.
- File uploads: type by magic bytes, size limit, random storage names, no execution.
- Audit log for admin, role and financial operations.
