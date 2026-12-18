# Quiz Master: API Audit (Phase 3)

Workload: 20261218-0001 · Date: 2026-12-18 · Source: `main` @ `bcc8850` · Author: Sonnet (medium), read-only audit

## 0. Scope and limits

| Item | State |
|---|---|
| Method | Static code read of the Spring Boot 2.7.3 backend (`controllers`, `services`, `SecurityConfig`, `JwtRequestFilter`) and the React callers in `quiz-master-frontend\src\services`. |
| Not done | The application was **not run** (MySQL is down). No request was sent. Status codes below are what the code implies; anything depending on framework runtime behaviour is tagged "Suspected (needs runtime)". |
| Paths | Backend sources are relative to `D:\quiz_master\quiz-master-backend\src\main\java\com\project\quizmasterbackend\` (shortened to `…\`). Frontend callers are in `D:\quiz_master\quiz-master-frontend\src\services\` (shortened to `FE\`). |
| Secrets | The JWT secret and DB password exist in source; neither is reproduced here. |

## 1. Endpoint inventory (every mapping)

Auth rules come from `…\configurations\SecurityConfig.java:41-76`. Anything not listed is `denyAll`. "USER/ADMIN" = authority string. Unauthenticated calls to protected URLs return 403 (no 401 entry point is configured).

| # | Method | Path | Handler (file:line) | Auth rule | Request | Response (success) | Other statuses (as coded) |
|---|---|---|---|---|---|---|---|
| 1 | POST | `/api/register` | `AuthController.java:20-23` | permitAll (`SecurityConfig:48`) | JSON `User` entity | 200, `User` entity incl. password hash and roles | duplicate username: `throw new Exception` gives 500; null password: likely 500 |
| 2 | POST | `/api/login` | `AuthController.java:25-28` | permitAll (`:49`) | JSON `LoginRequest {username,password}` | 200, `LoginResponse {user (incl. hash), jwtToken}` | wrong credentials: generic `Exception` gives 500 (not 401) |
| 3 | POST | `/api/category/` | `CategoryController.java:20-23` | ADMIN (`:51`) | `Category` entity | 200, `Category` | no validation; 403 if not ADMIN |
| 4 | GET | `/api/category/` | `:25-28` | USER or ADMIN (`:52`) | none | 200, `List<Category>` (all rows) | |
| 5 | GET | `/api/category/{categoryId}` | `:30-33` | USER or ADMIN | path id | 200, `Category` or **200 with empty body** if missing | non-numeric id: 400 (framework) |
| 6 | PUT | `/api/category/{categoryId}` | `:35-41` | ADMIN (`:53`) | `Category` entity | 200, saved `Category` | missing id: **400** with a plain string body; path id ignored for the save |
| 7 | DELETE | `/api/category/{categoryId}` | `:43-47` | ADMIN (`:54`) | path id | 200, boolean `true` | missing id: `delete(null)` gives 500; cascades to quizzes and results |
| 8 | POST | `/api/quiz/` | `QuizController.java:24-27` | ADMIN (`:56`) | `Quiz` entity | 200, `Quiz` | no validation |
| 9 | GET | `/api/quiz/` | `:29-32` | USER or ADMIN (`:57`) | none | 200, `List<Quiz>` (all, with category) | |
| 10 | GET | `/api/quiz/{quizId}` | `:34-37` | USER or ADMIN | path id | 200 `Quiz` or 200 empty body if missing | |
| 11 | GET | `/api/quiz/?catId=` | `:39-43` | USER or ADMIN | query `catId` | 200, `List<Quiz>` | missing category: `findByCategory(null)` (see API-22) |
| 12 | PUT | `/api/quiz/{quizId}` | `:45-51` | ADMIN (`:58`) | `Quiz` entity | 200, saved `Quiz` | missing id: 400 plain string |
| 13 | DELETE | `/api/quiz/{quizId}` | `:53-57` | ADMIN (`:59`) | path id | 200, boolean `true` | missing id: `EmptyResultDataAccessException` gives 500; cascades to questions and results |
| 14 | POST | `/api/question/` | `QuestionController.java:27-30` | ADMIN (`:61`) | `Question` entity (with nested `quiz.quizId`) | 200, `Question` | no `quiz` in body: NPE 500; unknown quiz: `NoSuchElementException` 500 |
| 15 | GET | `/api/question/` | `:32-35` | USER or ADMIN (`:62`) | none | 200, `List<Question>` of **every** question **with answers** | |
| 16 | GET | `/api/question/{questionId}` | `:37-40` | USER or ADMIN | path id | 200 `Question` incl. `answer`, or 200 empty body | |
| 17 | GET | `/api/question/?quizId=` | `:42-47` | USER or ADMIN | query `quizId` | 200, `Set<Question>` incl. `answer` | unknown quiz: NPE 500 |
| 18 | PUT | `/api/question/{questionId}` | `:49-55` | ADMIN (`:63`) | `Question` entity | 200, saved `Question` | missing id: 400 plain string |
| 19 | DELETE | `/api/question/{questionId}` | `:57-61` | ADMIN (`:64`) | path id | 200, boolean `true` | missing id: `delete(null)` 500; counter not decremented |
| 20 | POST | `/api/quizResult/submit?userId=&quizId=` | `QuizResultController.java:31-60` | USER only (`SecurityConfig:66`) | body `HashMap<String,String>` (questionId to chosen label) | 200, `QuizResult` entity (with nested quiz) | unknown quiz: NPE 500; non-numeric key: `NumberFormatException` 500; question with null answer: NPE 500 |
| 21 | GET | `/api/quizResult/?userId=` | `:62-67` | USER or ADMIN (`:68`) | query `userId` | 200, `List<QuizResult>` newest first | no ownership check |
| 22 | GET | `/api/quizResult/all` | `:69-74` | ADMIN (`:67`) | none | 200, `List<QuizResult>` (entire table) | |

All controllers carry `@CrossOrigin` with no arguments (all origins). Creates return 200, not 201. Total: 22 mappings across 5 controllers.

### 1.1 Frontend caller map

| Backend mapping | Caller (`FE\`) | URL used | Trailing-slash match |
|---|---|---|---|
| #1 | `authServices.js:6` | `/api/register` | exact |
| #2 | `authServices.js:33` | `/api/login` | exact |
| #3 | `categoriesServices.js:25` | `/api/category/` | exact |
| #4 | `categoriesServices.js:8` | `/api/category/` | exact |
| #6 | `categoriesServices.js:66` | `/api/category/{id}/` | **extra slash** |
| #7 | `categoriesServices.js:42` | `/api/category/{id}/` | **extra slash** |
| #8 | `quizzesServices.js:33` | `/api/quiz/` | exact |
| #9, #11 | `quizzesServices.js:11,14` | `/api/quiz/` and `/api/quiz/?catId=` | exact |
| #12 | `quizzesServices.js:74` | `/api/quiz/{id}/` | **extra slash** |
| #13 | `quizzesServices.js:50` | `/api/quiz/{id}/` | **extra slash** |
| #14 | `questionsServices.js:29` | `/api/question/` | exact |
| #17 | `questionsServices.js:9` | `/api/question/?quizId=` | exact |
| #18 | `questionsServices.js:70` | `/api/question/{id}` | no slash |
| #19 | `questionsServices.js:46` | `/api/question/{id}` | no slash |
| #20 | `quizResultServices.js:9` | `/api/quizResult/submit/?userId=&quizId=` | **extra slash** (mapping is `/submit`) |
| #21 | `quizResultServices.js:32` | `/api/quizResult/?userId=` | exact |
| #22 | `quizResultServices.js:38` | `/api/quizResult/all` | exact |
| #5, #10, #15, #16 | no caller found in the services | | not used by the SPA |

## 2. Trailing-slash behaviour (Spring Boot 2.7)

Spring Boot 2.7 uses Spring MVC 5.3, where trailing-slash matching is still **on by default** (`useTrailingSlashMatch=true`, deprecated, removed as default in Spring 6). So a mapping `/{categoryId}` also matches `/5/`, and `/submit` also matches `/submit/`. The extra-slash callers in section 1.1 therefore work. Mappings declared **with** a trailing slash (`"/"` under `/api/category`) match only the slash form, which is what the frontend sends. The Spring Security `antMatchers("/api/category/**")` patterns match both forms, so authorisation rules apply to the slash variants as expected. Caveat: `antMatchers("/api/register")` and `("/api/login")` do **not** match `/api/register/` (Spring Security's ant matcher does not ignore a trailing slash), so those two fall to `denyAll`; the SPA does not use that form. All of this is derived from framework defaults and is **Suspected (needs runtime)**; one request each (`DELETE /api/quiz/1/` and `POST /api/login/`) would settle it. The practical risk is that the behaviour changes on a move to Spring Boot 3, which would silently break the 6 extra-slash callers.

## 3. Findings

Priority: Critical / High / Medium / Low. Complexity: Small / Medium / Large.

### API-01 IDOR on quiz submission: `userId` is trusted from the query string
- **Location:** `…\controllers\QuizResultController.java:31-52`; `SecurityConfig.java:66`; caller `FE\quizResultServices.js:9`
- **Problem:** the result is stored for whatever `userId` the client sends; the authenticated principal is never consulted.
- **Why it matters:** any student can write results for another student, inflate or overwrite someone's history, or pollute reports. Fatal for exams, certificates and paid quizzes.
- **Fix:** take the user from the `Authentication` principal and delete the `userId` parameter (keep it accepted but ignored for one release for compatibility; log mismatches). Run the check in a service method.
- **Priority:** Critical · **Complexity:** Small · **Evidence:** Confirmed (code read)
- **Tests:** user A submits with `userId=B`: row is stored for A; no-token and ADMIN-token cases; contract test that the response `userId` equals the caller.

### API-02 IDOR on result retrieval
- **Location:** `…\controllers\QuizResultController.java:62-67`; `SecurityConfig.java:68`
- **Problem:** `GET /api/quizResult/?userId=` is open to any USER; any authenticated student can read any other student's marks, quiz names and attempt times.
- **Why it matters:** personal academic data exposure; sequential ids make enumeration trivial.
- **Fix:** derive the user from the token; for ADMIN allow a `userId` filter only within their organisation (target tenant model); return 403 otherwise.
- **Priority:** Critical · **Complexity:** Small · **Evidence:** Confirmed (code read)
- **Tests:** A requests B's results gives 403; ADMIN gets any; enumeration test over ids 1..N.

### API-03 Answer key exposed to students
- **Location:** `…\controllers\QuestionController.java:32-47` (#15, #16, #17); `SecurityConfig.java:62`; `…\models\Question.java:96-97` (no `@JsonIgnore`)
- **Problem:** USER-role calls to the question endpoints return the `answer` field for every question, also while the quiz is still being taken (`GET /api/question/?quizId=` is the exam-taking call, `FE\questionsServices.js:9`). The unscoped `GET /api/question/` returns every question of every quiz with answers.
- **Why it matters:** anyone with a browser dev tools open sees every correct answer, which defeats the product.
- **Fix:** separate DTOs: `StudentQuestionView` (no answer, shuffled options) for attempts; `AdminQuestionView` with the key, ADMIN-only/owner-only. Remove or restrict `GET /api/question/` (all questions). Because the admin UI reuses the same `Question` component, ship the admin view under a distinct admin path and keep the old path for ADMIN only (existing behaviour preserved for admins).
- **Priority:** Critical · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** USER response JSON has no `answer`; ADMIN response has it; contract test over every question-returning endpoint.

### API-04 Credential hash returned from register and login
- **Location:** `…\controllers\AuthController.java:21-27`; `…\models\LoginResponse.java:56`; `User` has no `@JsonIgnore` on `password`
- **Problem:** both responses serialise the `User` entity including `password` (BCrypt hash), `roles`, and Spring `UserDetails` accessors (`authorities`, `enabled`, `accountNonLocked` and so on). The SPA also stores the entire user object in localStorage (`FE\authServices.js:39`).
- **Why it matters:** hash leakage enables offline cracking; internal flags leak.
- **Fix:** response DTO `{userId, username, firstName, lastName, roles}`; mark `password` write-only.
- **Priority:** High · **Complexity:** Small · **Evidence:** Confirmed (code read); exact JSON shape Suspected (needs runtime)
- **Tests:** register/login response never contains `password`; schema test on the DTO.

### API-05 Mass assignment on register (client-controlled `userId`, `isActive`)
- **Location:** `…\controllers\AuthController.java:21`; `…\services\implementation\AuthServiceImpl.java:41-53`
- **Problem:** the raw `User` entity is bound from the body. `roles` is overwritten with USER, but `userId` and `isActive` come from the client. If a non-zero `userId` of an existing user is sent with a new username, `userRepository.save` treats the entity as existing and **merges over that user's row** (new username, new password hash, roles reset to USER).
- **Why it matters:** potential account takeover or demotion of an admin through an unauthenticated endpoint. Requires runtime confirmation; do not test against shared data.
- **Fix:** a `RegisterRequest` DTO with only username, password, names, phone; ignore ids; force `isActive` per policy.
- **Priority:** Critical (until disproved) · **Complexity:** Small · **Evidence:** Suspected (needs runtime, on a throwaway database)
- **Tests:** register with a body `userId` of an existing user must create a new row and leave the other untouched.

### API-06 No input validation anywhere
- **Location:** all controllers (`@RequestBody` without `@Valid`); `pom.xml` has no `spring-boot-starter-validation`
- **Problem:** empty titles, null passwords, negative counts, over-long text, a question with no options or answer, and an answer not in `option1..4` are all accepted. `numOfQuestions` and `iActive` are client-writable on create and update.
- **Why it matters:** data quality, NPEs at scoring time (`QuizResultController.java:44`), and trust in client-supplied counters.
- **Fix:** request DTOs with Bean Validation (`@NotBlank`, `@Size`, `@Pattern` for answer), server-owned fields (counter, ids) ignored.
- **Priority:** High · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** each invalid payload returns 400 with a field-error list; boundary tests for lengths.

### API-07 No global exception handling; many failures surface as 500
- **Location:** no `@ControllerAdvice` exists; examples: `AuthServiceImpl.java:45,68-70` (generic `Exception`), `CategoryServiceImpl.java:40`, `QuestionServiceImpl.java:26,49`, `QuizServiceImpl.java:41`, `QuestionController.java:44-45`
- **Problem:** bad credentials, duplicate username, delete of a missing id, add question for a missing/absent quiz, get questions of a missing quiz, malformed submit keys all end in 500 with Spring's default error body. The SPA reads `error.response.statusText` to tell users what happened (`FE\authServices.js:26-27`), so users see "Internal Server Error" for a typo in the password.
- **Why it matters:** wrong semantics for clients, alert noise, stack-trace leakage depending on `server.error.*`, impossible to build reliable UI states.
- **Fix:** `@RestControllerAdvice` mapping domain exceptions (`NotFound` 404, `Conflict` 409, `BadCredentials` 401, validation 400, `AccessDenied` 403) to one JSON error shape `{timestamp, status, code, message, fieldErrors[]}`; use `orElseThrow` in services.
- **Priority:** High · **Complexity:** Medium · **Evidence:** Confirmed (code read); the exact 500 body Suspected (needs runtime)
- **Tests:** table-driven test, one case per failure above, asserting status and error shape.

### API-08 PUT: wrong status, path id ignored, whole-entity overwrite
- **Location:** `CategoryController.java:35-41`, `QuizController.java:45-51`, `QuestionController.java:49-55`
- **Problem:** (a) a missing resource returns 400 where 404 is correct; (b) the saved entity is the **body**, not the path id: a body with a different or null id updates another row or **inserts a new one**; (c) the full entity is replaced, so omitted fields are nulled and `numOfQuestions` is overwritten from the client (see DB-04); (d) no optimistic locking, so concurrent edits silently overwrite each other.
- **Why it matters:** surprising data changes, duplicates created by "updates", lost edits.
- **Fix:** DTO update using the path id, 404 when absent, 409 on version conflict (`If-Match`/`version`), partial update with `PATCH` where useful.
- **Priority:** Medium · **Complexity:** Small · **Evidence:** Confirmed (code read)
- **Tests:** PUT with mismatched body id returns 400/ignored; PUT unknown id returns 404; stale version returns 409.

### API-09 GET by id returns 200 with an empty body when not found
- **Location:** `CategoryController.java:30-33`, `QuizController.java:34-37`, `QuestionController.java:37-40` (services return `null`, wrapped in `ResponseEntity.ok`)
- **Problem:** should be 404.
- **Why it matters:** the SPA cannot distinguish "not found" from "empty"; null reaches Redux state.
- **Fix:** `Optional` plus 404 via the advice (API-07).
- **Priority:** Medium · **Complexity:** Small · **Evidence:** Confirmed (code read); empty-body wire format Suspected (needs runtime)
- **Tests:** unknown id returns 404 for each resource.

### API-10 DELETE semantics: boolean body, 500 on missing, destructive cascades, no 204
- **Location:** `CategoryController.java:43-47`, `QuizController.java:53-57`, `QuestionController.java:57-61`; `CategoryServiceImpl.java:40`, `QuestionServiceImpl.java:49`, `QuizServiceImpl.java:41`
- **Problem:** returns `200 true`; a missing id gives 500 (`repository.delete(null)` throws `IllegalArgumentException`; `deleteById` throws `EmptyResultDataAccessException`). Deleting a category or quiz silently destroys dependants (DB-05/06) with no confirmation parameter. Delete is also not idempotent in effect.
- **Why it matters:** retried delete calls produce errors; accidental mass deletion.
- **Fix:** 204 on success, 404 (or idempotent 204) on missing, 409 when dependants exist unless an explicit admin setting allows the cascade (default: current behaviour, per org rule).
- **Priority:** High · **Complexity:** Small · **Evidence:** Confirmed (code read)
- **Tests:** delete twice; delete category with quizzes under each setting value.

### API-11 Response shapes are inconsistent and entity-based
- **Location:** all controllers (`ResponseEntity<?>` returning entities, booleans and strings); frontend wrappers differ per service (`FE\*Services.js`)
- **Problem:** success bodies are raw entities, a boolean (`true`), or a plain string (the 400 messages); errors have no common shape. Entities leak persistence structure (nested `quiz` with `category` inside every question and result).
- **Why it matters:** every schema change becomes an API break; the frontend carries per-endpoint parsing, return shapes (`data`, `statusText` string, `{isAdded,...}`) and no typed contract.
- **Fix:** response DTOs and a single envelope for errors; list endpoints return `{items, nextCursor}` (see API-12); publish an OpenAPI document and generate the client types.
- **Priority:** Medium · **Complexity:** Large · **Evidence:** Confirmed (code read)
- **Tests:** OpenAPI contract tests; snapshot tests of each DTO.

### API-12 No pagination (org rule: cursor-based)
- **Location:** `CategoryServiceImpl.java:24`, `QuizServiceImpl.java:25`, `QuestionServiceImpl.java:33`, `QuizResultServiceImpl.java:24,29` (`findAll()` / unbounded `findBy...`)
- **Problem:** every list returns the whole table; `GET /api/quizResult/all` returns every attempt ever made, reversed in memory (`QuizResultController.java:65,72`). Combined with EAGER mappings (DB-08) this is the main scaling risk.
- **Why it matters:** memory and response size grow without bound; the browser freezes on large tables.
- **Fix:** cursor pagination: `?limit=50&cursor=<opaque>` sorted by a stable indexed key (for example `(submitted_at DESC, id DESC)`), response `{items, nextCursor}`; hard cap on `limit`; indexes from the target schema. Keep the old unpaged response available behind the same path for one release (default behaviour unchanged unless `limit` is sent), per the "never remove functionality" rule.
- **Priority:** High · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** page through 1,000 rows with no duplicates or gaps while inserting concurrently; invalid/tampered cursor returns 400; `limit` cap enforced.

### API-13 No filtering or sorting; sort is done in controller memory
- **Location:** `QuizResultController.java:62-74`; `QuizController.java:39-43`
- **Problem:** only `catId` (quizzes), `quizId` (questions), `userId` (results) exist. No search by title, no quiz filter or date range on results, no sort parameter; ordering relies on insertion order reversed in Java.
- **Why it matters:** admin reporting (by quiz, by student, by date, by department) is not possible without downloading everything.
- **Fix:** whitelisted `sort` and filter params (`quizId`, `userId`, `from`, `to`, `status`), pushed to the database; dates `YYYY-MM-DD`.
- **Priority:** Medium · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** filter combinations; injection attempt on `sort` rejected.

### API-14 Duplicate and replayed submissions are accepted
- **Location:** `QuizResultController.java:31-58`
- **Problem:** every POST creates a new `quiz_results` row. A double click, a client retry after a timeout, or a deliberate resubmit with different answers produces multiple results for one attempt; there is no attempt identity, idempotency key or attempt limit. The SPA's unreliable timer auto-submit can also fire alongside a manual submit (see ARCHITECTURE_ANALYSIS section 5).
- **Why it matters:** inflated attempt counts, "best of N" gaming, ambiguous reports.
- **Fix:** server-side attempt (`start` returns `attemptId` and `expires_at`; `submit` is allowed once per attempt); `Idempotency-Key` header; unique `(user_id, idempotency_key)`; 409 on a second submit.
- **Priority:** High · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** submit twice with the same key returns the same result; concurrent double submit creates one row; submit after expiry returns 409/410.

### API-15 Scoring logic in the controller; wrong or missing checks
- **Location:** `QuizResultController.java:33-56`
- **Problem:** scoring is not in a service and is not transactional; `totalMarks` (`size()*10`) is computed and never used while marks per question is hard-coded to 5 (`:36`); a submitted question id is not checked to belong to the quiz, so answers for other quizzes' questions earn marks; a quiz that is not active, or not published, can still be submitted; unanswered or unknown ids are ignored silently; the response does not include total marks, pass/fail or percentage; a non-numeric key or null answer returns 500.
- **Why it matters:** wrong marks and exploitable scoring; hidden business rules; untestable.
- **Fix:** `AttemptService.submit()` in a transaction that loads the quiz's questions once, grades only those, returns `{obtainedMarks, totalMarks, percentage, passed}`; marks and pass mark come from the quiz row.
- **Priority:** High · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** foreign question ids ignored; all-correct, all-wrong and partial; inactive quiz rejected; malformed payload returns 400.

### API-16 Authorisation is role-only; no ownership; `isActive` never enforced
- **Location:** `SecurityConfig.java:51-68`; `QuizController.java:29-37`
- **Problem:** every ADMIN may edit or delete every category, quiz and question (no owner, no tenant); every USER may fetch every quiz, including inactive ones (`is_active` is stored but never checked); ADMIN cannot call submit (`POST /api/quizResult/**` is USER only), so admins cannot dry-run a quiz; the SPA has no role-based route guards either (ARCHITECTURE_ANALYSIS section 5). Method-level security is enabled (`@EnableGlobalMethodSecurity`) but no `@PreAuthorize` is used.
- **Why it matters:** blocks college/creator separation; students can discover draft or disabled quizzes.
- **Fix:** ownership/organisation check in the service layer for every read and write (RBAC plus resource scope); filter list endpoints by the caller's organisation; for USER hide inactive quizzes. Add an admin setting "restrict student view to active quizzes" (default off to keep current behaviour).
- **Priority:** High · **Complexity:** Large · **Evidence:** Confirmed (code read)
- **Tests:** matrix test role x endpoint x ownership (own, other organisation, none); inactive quiz hidden when the setting is on.

### API-17 Authentication behaviour: 403 instead of 401, JWT parse errors
- **Location:** `…\configurations\JwtRequestFilter.java:36-59`; `SecurityConfig.java:70`
- **Problem:** missing or bad token gets 403 (no `AuthenticationEntryPoint`), so the SPA cannot tell "login expired" from "not allowed"; the filter catches only `IllegalArgumentException` and `ExpiredJwtException`, so a malformed or wrongly signed token (`MalformedJwtException`, `SignatureException`) and a valid token for a since-deleted user (`UsernameNotFoundException`, `:51`) are likely to produce 500; messages are written with `System.out.println`; the token lives 10 hours with no refresh or revocation.
- **Why it matters:** poor session UX, noisy logs, no way to force logout on a compromised account.
- **Fix:** entry point returning 401 JSON, catch `JwtException` in the filter, short-lived access token plus refresh token, structured logging.
- **Priority:** Medium · **Complexity:** Medium · **Evidence:** Confirmed (code read); the 500 on malformed tokens Suspected (needs runtime)
- **Tests:** garbage token, expired token, token of a deleted user, each returns 401.

### API-18 Open CORS on every controller
- **Location:** `@CrossOrigin` at `AuthController.java:11`, `CategoryController.java:11`, `QuestionController.java:16`, `QuizController.java:13`, `QuizResultController.java:18`; `http.cors()` at `SecurityConfig.java:44`
- **Problem:** all origins, all methods are allowed on every endpoint, including login.
- **Why it matters:** with tokens in localStorage the main exposure is XSS, but permissive CORS widens abuse (credentialed requests from any site are not enabled by default, so the immediate risk is moderate).
- **Fix:** one central `CorsConfigurationSource` with an environment-configured allow-list.
- **Priority:** Medium · **Complexity:** Small · **Evidence:** Confirmed (code read)
- **Tests:** preflight from an unlisted origin is rejected.

### API-19 No brute-force or abuse protection on login and register
- **Location:** `AuthController.java:20-28`
- **Problem:** no rate limiting, lockout or CAPTCHA; unauthenticated register creates accounts without verification; no password policy.
- **Why it matters:** credential stuffing, spam accounts.
- **Fix:** rate limit per IP and per username, password rules in the DTO validation, email verification when email is added.
- **Priority:** Medium · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** 10 failed logins trigger 429; weak password rejected.

### API-20 Request design: ids in the query string, untyped answer body
- **Location:** `QuizResultController.java:31-32`
- **Problem:** `POST /submit?userId&quizId` mixes resource identity into the query string; the body is `HashMap<String,String>` (string keys that must parse as numbers, values are the `"optionN"` labels); the SPA also appends `/` before the query (`FE\quizResultServices.js:9`).
- **Why it matters:** hard to document and validate; invites the type errors in API-15.
- **Fix:** `POST /api/quizzes/{quizId}/attempts` (start) and `POST /api/attempts/{attemptId}/submit` with a typed body `{answers:[{questionId, selectedOptionIds[]}]}`; keep old paths as thin adapters (no functionality removed).
- **Priority:** Low · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** schema validation of the answer body.

### API-21 Concurrency: no version, no atomic counter
- **Location:** `QuestionServiceImpl.java:24-30`; entities have no `@Version`
- **Problem:** two admins adding questions at once can both read the same counter; two PUTs overwrite each other (see DB-04, DB-07).
- **Why it matters:** silent data loss.
- **Fix:** `@Version`, transactional services, 409 on conflict.
- **Priority:** Medium · **Complexity:** Small · **Evidence:** Confirmed (code read); lost update itself Suspected (needs runtime, concurrent test)
- **Tests:** concurrent add and edit tests.

### API-22 Edge cases on list filters and the question list per quiz
- **Location:** `QuizController.java:39-43`; `QuestionController.java:42-47`
- **Problem:** `GET /api/quiz/?catId=999` passes `null` to `findByCategory(category)`; Spring Data turns a null parameter into an `IS NULL` test, so it probably returns **quizzes with no category** instead of an empty list or 404. `GET /api/question/?quizId=999` dereferences a null quiz and returns 500.
- **Why it matters:** wrong data shown for a bad id.
- **Fix:** look the parent up with `orElseThrow` (404) or query by id column (`findByCategoryCatId`).
- **Priority:** Low · **Complexity:** Small · **Evidence:** Confirmed (code read) for the question case; Suspected (needs runtime) for the category case
- **Tests:** unknown category/quiz ids return 404 or empty list consistently.

### API-23 Frontend error handling couples to `statusText`
- **Location:** `FE\authServices.js:26-27,49`, `FE\categoriesServices.js:14-16` and all other services (`error.response.statusText`)
- **Problem:** `statusText` is empty over HTTP/2 and is not stable; a network error has no `error.response`, so the catch block itself throws `TypeError`; services return a string on failure in some functions and an object in others; the token is passed as a parameter from every caller and `console.log` prints responses (including the user object with the hash) in production.
- **Why it matters:** blank error messages and unhandled exceptions in the UI; sensitive data in the console.
- **Fix:** one axios instance with an interceptor (auth header, 401 handling, normalised `{status, code, message}` error); remove logging of payloads. Applies to every service.
- **Priority:** Medium · **Complexity:** Medium · **Evidence:** Confirmed (code read)
- **Tests:** simulate network failure and 401, 404, 409, 500 and assert one consistent error object.

### API-24 Trailing-slash inconsistency between callers and mappings
- **Location:** `FE\categoriesServices.js:42,66`; `FE\quizzesServices.js:50,74`; `FE\quizResultServices.js:9` versus mappings in section 1
- **Problem:** six callers use a trailing slash that the mapping does not declare; they work only through Spring MVC's deprecated trailing-slash matching (section 2), while the question service omits it.
- **Why it matters:** breaks silently on Spring Boot 3 or if a gateway normalises URLs.
- **Fix:** pick one convention (no trailing slash), keep backend tolerant until the frontend is changed, and set `useTrailingSlashMatch` explicitly.
- **Priority:** Low · **Complexity:** Small · **Evidence:** Confirmed (code read) for the inconsistency; the working behaviour Suspected (needs runtime)
- **Tests:** a request per mapping with and without a trailing slash.

## 4. Missing APIs

| Area | Missing endpoint (suggested) | Needed for |
|---|---|---|
| Identity | `GET /api/me`, `PUT /api/me`, change password, forgot/reset password, email verification | profile, recovery |
| Identity | refresh token, logout (server-side revoke) | session security (API-17) |
| Users | admin list/search/disable/role assignment, create first admin | multi-role, colleges |
| Organisation | CRUD for organisations, departments, memberships, invites | multi-tenant target |
| Quiz lifecycle | publish / close / archive transitions | quiz state machine |
| Attempts | start attempt, save answer (autosave), submit, get attempt, list own attempts | lifecycle (API-14, API-15) |
| Results | result detail with per-question review, export (CSV), analytics by quiz and department | reports |
| Questions | bulk import (CSV), reorder, image upload | content creation |
| Payments | create order, payment webhook, entitlements, refunds | paid quizzes |
| Platform | health/readiness, API version, OpenAPI docs | operations |

## 5. Duplicate or overlapping endpoints

| Overlap | Detail | Recommendation |
|---|---|---|
| `GET /api/question/?quizId=` and `quiz.getQuestions()` | questions of a quiz are available only via this filter (the `Quiz` JSON hides them), while the service also has an unused `getQuestionsByQuiz` (`QuestionServiceImpl.java:52-55`) that the controller bypasses | use the service method, 404 on unknown quiz |
| `GET /api/question/` (all) and `GET /api/question/{id}` | no caller in the SPA; the first exposes all answers | remove for USER; admin-only paginated |
| `GET /api/category/{id}`, `GET /api/quiz/{id}` | no SPA caller (list and filter calls are used) | keep (needed for deep links) but return 404 correctly |
| Two `getQuizResults` handlers (`QuizResultController.java:62,69`) | `?userId=` and `/all` differ only by scope | one `GET /api/quizResult` with filters and role-based scope |
| `POST /api/quizResult/submit` and other quiz resources | action verbs in the path | move to the attempts resource (API-20) |

## 6. Findings summary

| ID | Title | Priority | Complexity | Evidence |
|---|---|---|---|---|
| API-01 | IDOR on submit (`userId` trusted) | Critical | Small | Confirmed |
| API-02 | IDOR on result retrieval | Critical | Small | Confirmed |
| API-03 | Answer key exposed to students | Critical | Medium | Confirmed |
| API-04 | Password hash in register/login responses | High | Small | Confirmed (shape Suspected) |
| API-05 | Mass assignment on register (userId overwrite) | Critical | Small | Suspected (needs runtime) |
| API-06 | No input validation | High | Medium | Confirmed |
| API-07 | No global exception handling, 500s | High | Medium | Confirmed |
| API-08 | PUT: 400 instead of 404, body id used, no locking | Medium | Small | Confirmed |
| API-09 | GET missing id returns 200 empty | Medium | Small | Confirmed |
| API-10 | DELETE: 500 on missing, destructive cascades | High | Small | Confirmed |
| API-11 | Inconsistent entity-based responses | Medium | Large | Confirmed |
| API-12 | No (cursor) pagination | High | Medium | Confirmed |
| API-13 | No filtering/sorting | Medium | Medium | Confirmed |
| API-14 | Duplicate/replayed submissions | High | Medium | Confirmed |
| API-15 | Scoring in controller, missing checks | High | Medium | Confirmed |
| API-16 | Role-only authz, no ownership, `isActive` unenforced | High | Large | Confirmed |
| API-17 | 403 for unauthenticated, JWT parse errors | Medium | Medium | Confirmed (500 Suspected) |
| API-18 | Open CORS everywhere | Medium | Small | Confirmed |
| API-19 | No brute-force protection | Medium | Medium | Confirmed |
| API-20 | Query-string ids, untyped answer body | Low | Medium | Confirmed |
| API-21 | No versioning, lost updates | Medium | Small | Confirmed (lost update Suspected) |
| API-22 | Unknown parent id edge cases | Low | Small | Confirmed / Suspected |
| API-23 | Frontend couples to `statusText`, logs payloads | Medium | Medium | Confirmed |
| API-24 | Trailing-slash inconsistency | Low | Small | Confirmed (behaviour Suspected) |

Counts: Critical 4, High 8, Medium 9, Low 3 (total 24). Not verified at runtime: every item tagged Suspected, all wire-level status codes and bodies, and the trailing-slash behaviour.
