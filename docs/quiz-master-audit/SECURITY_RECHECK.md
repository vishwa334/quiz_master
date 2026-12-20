# Security re-check (Phase 14b)

Date: 2026-12-20. Branch `feat/20261220-0001-phase14`. Every row of `SECURITY_AUDIT.md` (SEC-01 to SEC-21) was checked again against the code as it is now, with a test where a test can prove it. Test names are in `quiz-master-backend/src/test/java/com/project/quizmasterbackend/`.

Status words: **Fixed** (was open, closed in Phase 14b with a test), **Verified** (closed in an earlier phase, proven again now), **Owner action** (cannot be done in the code), **Accepted** (a decision, with the reason).

## Result per ID

| ID | Topic | Status | Evidence |
|---|---|---|---|
| SEC-01 | Secrets in the repository | Owner action | The current tree holds no secret: `application.properties` only reads environment variables, `.env` is not tracked, `.env.example` is. The old password in git history must be rotated by the owner; history was not searched here (printing it would expose it). |
| SEC-02 | JWT forging | Fixed (hardened) | Secret from `JWT_SECRET`, at least 32 bytes or the application does not start. Phase 14b adds `iss` and `aud` (both required) and a `pwv` fingerprint of the password hash, so a token dies when the password changes or is reset. `configurations/JwtUtilTest` (alg none, tampered payload and signature, expired, wrong issuer or audience, old token after a password change) and `it/SecurityHardeningIntegrationTest` (forged and tampered tokens against the real API, password change ends old tokens and returns a new one in `X-Auth-Token`). jjwt stays 0.11.5: no advisory against it. |
| SEC-03 | Answer key to students | Verified | `ExamEngineIntegrationTest.assertNoSecrets` on every student payload; `QuizExamIntegrationTest` (legacy `GET /api/question/...` has no `answer` for non-admins); new `MustHaveRegressionIntegrationTest.case1_...` (no correct flag, no explanation, no marks in any student response, review and result card closed until publication, review open afterwards). |
| SEC-04 | Results by `userId` (IDOR) | Verified | `it/TenantIdorIntegrationTest.theOldResultListShowsOnlyTheCallersOwnResultsWhateverIdIsAsked`; `QuizResultController` uses the signed-in user; `/api/quizResult/all` is the platform admin only (access matrix). |
| SEC-05 | Mass assignment on register | Verified, tested | `MustHaveRegressionIntegrationTest.case3_...` (userId, id, roles, role, active, enabled, mustChangePassword, emailVerified are ignored; the account has only USER); `SecurityHardeningIntegrationTest` (same, plus a scan of every request body class, see "Extra checks"). |
| SEC-06 | Password hash in responses | Verified | `DtoExposureTest` (unit), `OrganisationIntegrationTest` (login body has no `password`), `SecurityHardeningIntegrationTest` (error and duplicate-account bodies). |
| SEC-07 | Result manipulation | Verified | `MustHaveRegressionIntegrationTest.case4_...` (question of another quiz and option of another question refused and not stored, score never above the maximum, a second submit changes nothing, answers after submit are 409, attempts used up is 409); `ExamEngineIntegrationTest`. |
| SEC-08 | Timer only on the client | Verified | `MustHaveRegressionIntegrationTest.case5_...` (past deadline plus grace: saves refused with 409, the server job closes and marks it `AUTO_SERVER`); `ExamEngineIntegrationTest.theDeadlineClosesSavesAndTheJobSubmitsForgottenAttempts`. |
| SEC-09 | Unpublished quizzes readable | Verified | `ExamEngineIntegrationTest` (`QUIZ_NOT_PUBLISHED`, `EXAM_CLOSED`), `QuizCatalogIntegrationTest`, `PublicQuizIntegrationTest`. |
| SEC-10 | No role guards in the frontend | Verified | `ProtectedRoute.test.js` and the role-guard tests of Phases 6 to 13 (frontend, 396 tests). The server decides in any case: see the access matrix. |
| SEC-11 | CORS open to all | Verified, tested | Central allow-list from the environment. `SecurityHardeningIntegrationTest.onlyTheConfiguredOriginMayReadTheApiFromABrowser`. |
| SEC-12 | CSRF disabled | Accepted | Bearer token in a header, no cookie authentication, so a forged cross-site request carries no credential. Revisit if tokens ever move to cookies (see SEC-13). |
| SEC-13 | Token in localStorage, no CSP | Fixed (headers); Owner decision (token storage) | API answers now carry `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'`, `Referrer-Policy: strict-origin-when-cross-origin`, `Strict-Transport-Security` (1 year, subdomains), `Permissions-Policy` (camera, microphone, geolocation, payment, usb off), `X-Content-Type-Options: nosniff`, no sniffing and no framing. The HTML pages the backend serves for search engines have their own CSP. Test: `SecurityHardeningIntegrationTest.everyAnswerCarriesTheSecurityHeaders`, `thePagesTheServerRendersMayNotBeFramedButStillRunTheApp`, `anImageIsServedSandboxedAndNeverSniffed`. Moving the token to an httpOnly cookie is an architecture change and needs an owner decision. The single-page app's own host must send the same headers plus a script CSP: that is deployment configuration for Phase 15, no hosting information exists yet. |
| SEC-14 | SQL injection | Verified | Derived and parameterised queries only. The SQL strings that are built by joining use fixed column expressions from the code, never request text. `TenantIdorIntegrationTest.sqlInjectionPayloadsInSearchesAndFiltersAreOnlyData` (payloads in every search and report filter: no 5xx, no extra rows, tables intact). Actuator and the H2 console are not reachable (access matrix, unmapped paths). |
| SEC-15 | No rate limit on login and register | Fixed | New `AuthAbuseGuard`: a wrong sign-in is counted per address and per account (limits 8 failures for the pair; 80 for a whole address; 32 for one account; 15 minutes); a good sign-in clears the pair; new accounts 20 an hour per address. Limits are settings (`AUTH_LOGIN_MAX_FAILURES`, `AUTH_REGISTER_MAX_PER_HOUR`, 0 turns a limit off). The answer is the same 429 `RATE_LIMITED` for known and unknown names. Forgot password, e-mail verification, contact form and the public verification page already had limits. Tests: `AuthAbuseGuardTest`, `PublicRateLimiterTest`, `it/AuthAbuseIntegrationTest` (own Spring context with small limits). Behind a reverse proxy set `FORWARD_HEADERS_STRATEGY=framework` so the real client address is used. |
| SEC-16 | Password policy | Fixed | 8 to 72 characters, and now at most 72 UTF-8 bytes (BCrypt ignores the rest, so a long multi-byte password was silently shortened); login fields are capped at 255. `SecurityHardeningIntegrationTest.passwordsMustBeLongEnoughAndFitWhatTheHashingReadsAll`. |
| SEC-17 | Error leakage | Verified, tested | `SecurityHardeningIntegrationTest` (hostile requests of many kinds, such as malformed bodies, huge paths, wrong methods and wrong media types, never produce a 5xx or a stack trace, class name, SQL text or file path in the answer). `GlobalExceptionHandler`. |
| SEC-18 | Actuator | Verified, tested | Every non-API path is denied: `AccessMatrixIntegrationTest.anythingNotMappedIsClosedToEveryone` (401 anonymous, 403 for everyone else, including `/actuator/*`, `/h2-console`, `/v3/api-docs`). |
| SEC-19 | Outdated dependencies | Fixed | Spring Boot 3.3.5 to 3.5.16 and the other upgrades in `DEPENDENCY_SCAN.md`; backend: 146 advisories to 3 (2 libraries, no fix in the Spring Framework 6 line, not reachable). Frontend: critical 8 to 1 and high 36 to 14, the rest all inside `react-scripts` (build and development tools, not shipped). |
| SEC-20 | Logging of user data | Verified | No `System.out`, no `console.log` of users in `src`. The mail queue logs only the error type. |
| SEC-21 | Unlimited attempts | Verified | `ExamEngineIntegrationTest` (`ATTEMPTS_EXHAUSTED`) and `MustHaveRegressionIntegrationTest.case4_...`. |

## Phase 14b findings that were not in the audit

| Finding | Severity | Fix | Test |
|---|---|---|---|
| 14 college-admin write endpoints (department, member and profile changes) ran validation before the permission check, so a teacher or student got 400 with field names instead of 403 | Low | URL-level role rules in `SecurityConfig` before `/api/org/**` | `AccessMatrixIntegrationTest` |
| A mail problem while a student submitted, an examiner published results, a certificate was issued or a payment was confirmed made the whole action fail with 500 (the mail was queued inside the same transaction and its failure rolled everything back) | High | New `MailAfterCommit`: the mail is queued after the action has committed, in its own transaction, and a failure is only logged | `MustHaveRegressionIntegrationTest.case8_...` |
| A password-guessing attempt through `POST /api/me/password` with a stolen token had no limit | Low | 10 tries per 15 minutes per account | `SecurityHardeningIntegrationTest` |
| `EmailNotificationsIntegrationTest` failed when other test classes left mails waiting in the shared test schema | Test only | The test parks older waiting mails first | `EmailNotificationsIntegrationTest` |
| Full test runs ran out of PostgreSQL connections as more Spring contexts were cached | Test only | One idle connection per cached context in the test settings | full run |

## Access matrix (item 1)

`it/AccessMatrixIntegrationTest` reads every mapped endpoint from `RequestMappingHandlerMapping` and calls each as anonymous, student, teacher, college admin, creator and platform admin (more than 1000 calls). A table in the test says which of the six may use each endpoint; denied callers must get 401 (anonymous) or 403 `FORBIDDEN` (signed in), allowed callers must get neither. A new endpoint without an entry in the table fails the build, and so does an entry for an endpoint that no longer exists.

## Tenant and ownership checks (item 2)

New in `it/TenantIdorIntegrationTest` (one creator against another, one college against another, the old API): quizzes, questions, attempts, results, summaries, certificates, students, learning items, media, earnings, payments, receipts, refunds, members and audit log.

Already covered, not repeated:

| Area | Existing test |
|---|---|
| Members and departments across colleges | `OrganisationIntegrationTest.isolationMatrix` |
| Attempts: another student, staff scope | `ExamEngineIntegrationTest` |
| Result cards, PDF, review, certificates | `ResultsCardsIntegrationTest.whoMayOpenAResultCardAndItsPdf` |
| Payments, receipts, refund requests of another buyer | `PaymentsDemoIntegrationTest` |
| Member imports | `MemberImportIntegrationTest` |
| Questions, question imports, quizzes of another college | `QuizCatalogIntegrationTest` |
| Reports, exports, dashboards | `ReportsTenantIntegrationTest`, `ExportsIntegrationTest`, `DashboardsIntegrationTest` |
| Learning items and notes | `LearningAccessIntegrationTest` |
| Creator media | `CreatorIntegrationTest` |
| Organisation claim in a token for an organisation the user is not in | `SecurityHardeningIntegrationTest` |

## The eight must-have cases (item 3)

All in `it/MustHaveRegressionIntegrationTest`, on PostgreSQL. The payment cases use the real Stripe adapter with a fake test secret and signatures computed in the test.

| # | Case | Test method | Note |
|---|---|---|---|
| 1 | No answer or explanation to a student before publication | `case1_...` | Also checks the review and the result card are closed, then open after publishing |
| 2 | User A cannot read, save, submit or start as user B | `case2_...` | Staff of the owning college get 409 "not ready" for a running attempt's card, everybody else 404 |
| 3 | Register ignores userId, roles, active | `case3_...` | |
| 4 | Score within the total; foreign answers ignored; second submit | `case4_...` | A second submit returns the same result (200) and changes nothing: this application is idempotent here, the 409s are for saving after submit and for used-up attempts |
| 5 | Submit after deadline plus grace | `case5_...` | |
| 6 | Teacher of college B gets 404 for college A | `case6_...` | |
| 7 | Payment paid only after a verified signature; replay is harmless | `case7_...` | No header, made-up header, other secret, changed body, old timestamp, wrong amount: all leave it PENDING; the right one pays once; a replay answers "duplicate"; a re-sent event under a new id books nothing twice |
| 8 | Mail outage does not fail a submission | `case8_...` | Every mail queue call fails; submit and publish still succeed |

## Extra checks (item 5)

| Check | Result | Test |
|---|---|---|
| Mass assignment on request bodies | A scan of every request body class fails on any field named like an identity, role, state, owner or price unless it is listed with a reason; extra JSON fields are ignored | `SecurityHardeningIntegrationTest` (scan, quiz, department, profile bodies, the legacy category endpoint) |
| Uploads | Images and documents are checked by content (magic bytes), size and name; a path in the file name or key never leaves the media folder; a CSV import must be small text | `SecurityHardeningIntegrationTest` (images, notes, CSV, media key), `LocalDiskStorageServiceTest` |
| HTML sanitising | Scripts, event handlers, `javascript:` links removed from rich text on the server and in the browser | `SecurityHardeningIntegrationTest`, `RichTextTest`, frontend DOMPurify tests |
| Open redirect | Server: no redirect takes a user-supplied address. Frontend: `safeReturnTo` accepts only a path of this site | `Security14b.test.js` (hostile return addresses), existing `ProtectedRoute` tests |
| Security headers | See SEC-13 | `SecurityHardeningIntegrationTest` |
| Stack traces in errors | None | `SecurityHardeningIntegrationTest` |
| JWT tampering, expiry, `alg: none` | Refused | `JwtUtilTest`, `SecurityHardeningIntegrationTest` |
| Rate limits on login, register, forgot, contact, verify | All limited | `AuthAbuseIntegrationTest`, `PublicVerifyRateLimitIntegrationTest`, `EmailNotificationsIntegrationTest` |

## Not done, and why

| Item | Why |
|---|---|
| Rotation of the secret that was once committed (SEC-01) | Owner action; needs the owner's accounts |
| httpOnly cookie instead of localStorage (SEC-13) | Architecture change; owner decision |
| Security headers and script CSP on the single-page app's host | Deployment configuration; Phase 15 |
| Other mails still queued inside their action's transaction: learning item mails, exports, member imports, account mails (password reset and change, e-mail change), quiz assigned or rescheduled, reminders, contact form, platform role change | These are the point of the "email after commit" carry-over; the helper `MailAfterCommit` exists now and the five paths that the must-have cases name (submit, publish, certificate, payment) use it |
