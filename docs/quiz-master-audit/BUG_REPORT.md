# Quiz Master: Bug Report

Workload 20261218-0001 · 2026-12-18 · Source `main` @ `bcc8850`
Verification: **C** = confirmed by reading the code path end to end · **S** = suspected, needs a running app (MySQL was not available 2026-12-18).
Paths: `BE` = `quiz-master-backend/src/main/java/com/project/quizmasterbackend/`, `FE` = `quiz-master-frontend/src/`.

| ID | Cat | Module | Location | Current behaviour → problem | Why it matters | Expected / fix | Pri | Size | Ver | Tests |
|---|---|---|---|---|---|---|---|---|---|---|
| BUG-01 | G | Config | `resources/application.properties` | DB root password committed | Credential leak in git history | Env vars / profile, rotate password | Critical | S | C | Startup fails without env var; grep repo for secrets in CI |
| BUG-02 | G | Auth | `BE configurations/JwtUtil.java:57` | JWT key is a short constant string | Anyone can forge ADMIN tokens | 256-bit secret from env; reject short keys | Critical | S | C | Token signed with old key → 401 |
| BUG-03 | G | Question | `BE controllers/QuestionController.java:212-217`, `models/Question.java` | `GET /api/question/?quizId` returns `answer` to USER | Answer key leak before submission | Student DTO without `answer`; admin endpoint keeps it | Critical | M | C | USER response has no `answer` field |
| BUG-04 | F | Result | `BE controllers/QuizResultController.java:283-284, 310` | `userId` taken from query string, no ownership check | Submit/read results as any user (IDOR) | Use authenticated principal | Critical | S | C | USER A cannot read/submit for B → 403 |
| BUG-05 | G | Auth | `BE controllers/AuthController.java`, `models/User.java` | Login/register return `User` entity incl. password hash | Hash exposure | UserResponse DTO | High | S | C | Response JSON lacks `password` |
| BUG-06 | G | Auth | `BE controllers/AuthController.java:149`, `AuthServiceImpl.java:603` | Register binds entity: client can send `userId`, `active`; `save()` with existing id **merges**, overwriting that user | Account takeover of any user incl. admin (new username + victim id) | RegisterRequest DTO; never accept id | Critical | S | S (strong: JPA `save` merges on non-null id) | Register with `userId` of admin → admin untouched |
| BUG-07 | B | Result | `QuizResultController.java:286-300` | Marks: total = n×10 (unused), per question 5; answers map may include question ids from **other quizzes** and duplicate keys counted | Score can exceed max; wrong totals | Score only questions of this quiz; marks from config; move to service | High | M | C | Answer for foreign quiz ignored; score ≤ total |
| BUG-08 | B | Result | same | Unlimited resubmits; no attempt/start time; no server timer | Cheating, duplicate results | Attempt entity, server deadline, idempotent submit | High | L | C | Second submit → 409 |
| BUG-09 | B | Quiz | `QuizController`/`QuizServiceImpl` | `isActive` never enforced; inactive quizzes listed and attemptable for USER | Unpublished content exposed | Filter for USER; reject attempt | High | S | C | USER list excludes inactive |
| BUG-10 | B | Question | `QuestionServiceImpl.java:668-689` | Add increments `numOfQuestions`; delete/move never decrements | Counter drift → wrong time/marks shown | Derive count by query | Medium | S | C | Delete question → count decreases |
| BUG-11 | B | All CRUD | Category/Quiz/Question services `delete*` | Delete of missing id → `delete(null)` → 500; get missing → 200 `null` | Wrong status codes | 404 via exception handler | Medium | S | C | DELETE unknown → 404 |
| BUG-12 | B | All CRUD | `*Controller.update*` | PUT ignores path id, saves body (body id may differ, or be null → creates new row) | Updates wrong record | Load by path id, copy fields | High | S | C | PUT /1 with body id 2 updates 1 only |
| BUG-13 | B | Auth | `AuthServiceImpl.java:606,626-628` | Errors thrown as `Exception` → 500 for duplicate user / bad credentials | Clients cannot distinguish; no 401/409 | Global handler: 401, 409 | Medium | S | C | Bad password → 401 |
| BUG-14 | D | Category | `models/Category.java` | Delete category cascades to quizzes → questions → results | Admin click wipes student history | Block delete when quizzes exist / soft delete | High | S | C | Delete used category → 409 |
| BUG-15 | D | User | `models/User.java:481` | `@ManyToMany(cascade=ALL)` to roles | Deleting/merging user can cascade to shared role rows | Remove cascade | Medium | S | C | Delete user keeps roles |
| BUG-16 | B | Bootstrap | `QuizMasterBackendApplication.java` | Roles re-saved each start; no first-admin path | Admin must be inserted by hand in DB | Flyway seed + admin bootstrap from env | Medium | S | C | Fresh DB has roles |
| BUG-17 | M | Build | `pom.xml` `mainClass`, `src/test/.../examportalbackend` | Points to non-existent class/package | Repackaged jar may not start; test package stale | Fix names | Medium | S | S (jar built; start not tested) | `java -jar` starts |
| BUG-18 | C | Exam | `FE pages/users/UserQuestionsPage.js:28-40` | Interval closes over initial `timeRemaining`; never reaches 0 → **no auto-submit**; visible timer commented out | Time limit not enforced | Fix effect; server deadline is authoritative | High | M | C | Timer hits 0 → submitted once |
| BUG-19 | C | Exam | `UserQuestionsPage.js:43` | `submitQuizHandler(answers, true)` passes answers as `isTimesUp` | Wrong branch | Correct args | Medium | S | C | — |
| BUG-20 | C | Exam | `components/Question.js`, localStorage `answers` | Answers stored globally, never cleared after submit | Previous quiz's answers sent with next quiz | Key by attempt, clear on submit | High | S | C | New quiz starts empty |
| BUG-21 | C | Exam | `UserQuizzesPage.js`, `UserQuizManualPage.js`, `AdminQuizzesPage.js` | Shows 1 min/q, 5 or 2 marks/q; manual text "submit within **N**" lacks unit; mentions PDF result that doesn't exist | Users misinformed | Read rules from quiz config | Medium | S | C | Values match backend |
| BUG-22 | C | Admin | `AdminAddQuiz.js` | `maxMarks`, `numberOfQuestions` inputs are never sent | Admin input silently dropped | Persist or remove | Medium | S | C | — |
| BUG-23 | C | Admin | `AdminAddQuiz.js` sends `isActive`; entity field `iActive` (Lombok `isIActive`) | Publish flag likely not bound | Quizzes never published / flag ignored | Rename field `active`, DTO | Medium | S | S | Publish toggle persists |
| BUG-24 | C | Routing | `FE App.js` | No role guard; USER can open `/admin*` pages (API still blocks writes) | Confusing UX, info leak of admin UI | `ProtectedRoute` by role | Medium | S | C | USER → /adminQuizzes redirects |
| BUG-25 | C | State | `reducers/quizzesReducer.js` (and peers) | Mutates state (`splice` on state array) | Stale UI after delete/update | Immutable updates | Low | S | C | — |
| BUG-26 | C | Auth | `components/Header.js` | `loginReducer.user.roles` read when user null → crash on stale token; `profilePageUrl` computed but unused | Blank page | Null-safe, use it | Low | S | C | — |
| BUG-27 | C | Exam | `UserQuestionsPage.js:7` | `Number.prototype.zeroPad` patched on every render | Global prototype pollution | Util function | Low | S | C | — |
| BUG-28 | J | All | services/controllers | `System.out.println`/`console.log` of user data and tokens' errors | Noise, data in logs | SLF4J / remove | Low | S | C | — |
| BUG-29 | C | Exam | `UserQuestionsPage.js` | Refresh/close loses timer; answers persist but quiz restarts | Unfair attempts | Server attempt with deadline, resume | Medium | M | C | Refresh keeps remaining time |
| BUG-30 | E | All | Controllers | `@CrossOrigin` on all controllers (any origin) | Any site can call the API with a stolen token | Single CORS config, allow-list | Medium | S | C | Foreign origin rejected |

Counts: Critical 5 · High 8 · Medium 13 · Low 4 (30 total).
