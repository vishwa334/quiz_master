# Quiz Master: Architecture Analysis (Phase 1)

Workload: 20261218-0001 · Date: 2026-12-18 · Source: `main` @ `bcc8850`

## 1. Request flow

```
Browser (React SPA, Redux)
  │ axios + "Authorization: Bearer <jwt>" (token read from localStorage)
  ▼
CRA dev proxy /api → 127.0.0.1:8081            (no production proxy/server config)
  ▼
JwtRequestFilter → SecurityConfig (URL + HTTP-method rules, role = authority string)
  ▼
Controller (entities in/out, no DTOs, no @Valid)
  ▼
Service interface → *ServiceImpl (thin CRUD; no @Transactional)
  ▼
Spring Data JPA repository → MySQL (schema by ddl-auto=update)
```

## 2. Backend modules

| Module | Controller | Service | Notes |
|---|---|---|---|
| Auth | `AuthController` `/api/register`, `/api/login` | `AuthServiceImpl`, `UserDetailsServiceImpl` | Register binds the raw `User` entity; new users get role USER; returns `User` (with password hash) |
| Category | `CategoryController` `/api/category/` | `CategoryServiceImpl` | CRUD; delete cascades to quizzes |
| Quiz | `QuizController` `/api/quiz/` | `QuizServiceImpl` | CRUD + filter by `catId`; `isActive` field exists but nothing enforces it |
| Question | `QuestionController` `/api/question/` | `QuestionServiceImpl` | CRUD + list by `quizId`; add increments `quiz.numOfQuestions`, delete does not decrement |
| Result | `QuizResultController` `/api/quizResult/` | `QuizResultServiceImpl` | **Scoring logic lives in the controller**; userId from query string |
| Security | `SecurityConfig`, `JwtRequestFilter`, `JwtUtil` | | Stateless JWT, HS256, 10 h expiry, BCrypt passwords, CSRF off, `denyAll` default |
| Bootstrap | `QuizMasterBackendApplication` | | Seeds roles USER and ADMIN on every start; no way to create the first ADMIN except via the database |

## 3. Data model (as built by Hibernate)

| Entity / table | Key fields | Relationships |
|---|---|---|
| `users` | user_id, username (unique), password, first/last name, phone, is_active | M:N `roles` via `user_role` (**cascade ALL**) |
| `roles` | role_name (PK) | |
| `categories` | catId, title, description | 1:N quizzes (cascade ALL) |
| `quizzes` | quizId, title, description, is_active, num_of_questions | N:1 category (EAGER); 1:N questions, 1:N results (EAGER, cascade ALL) |
| `questions` | quesId, content, image, option1–4, answer (stores `"option1"`…`"option4"`) | N:1 quiz (EAGER) |
| `quiz_results` | quizResId, user_id (plain column, **no FK**), total_obtained_marks, attempt_datetime (**String**) | N:1 quiz (EAGER) |

Missing for a quiz lifecycle: attempt entity, per-answer records, start/end time, status, pass marks, marks per question, quiz owner, tenant.

## 4. Security model

| Rule | Effect |
|---|---|
| `/api/register`, `/api/login` | public |
| GET category/quiz/question | USER or ADMIN, so **students can read answers** |
| POST/PUT/DELETE category/quiz/question | ADMIN |
| POST `/api/quizResult/**` | USER |
| GET `/api/quizResult/all` | ADMIN; GET `/api/quizResult/?userId=` USER or ADMIN, **no ownership check** |
| anything else (incl. actuator) | denied |

Additional: `@CrossOrigin` (all origins) on every controller; JWT secret and DB password hard-coded; logging via `System.out.println`.

## 5. Frontend architecture

| Area | Implementation |
|---|---|
| Routing | `App.js`, flat list of 23 routes; **no route guards by role**. Each page only checks that a token exists |
| State | Redux slices: login, register, categories, quizzes, questions, quizResult. Services return mixed shapes (data, `statusText` string or `{isAdded,…}`) |
| Auth storage | JWT + full user object in `localStorage` (XSS-readable); logout = `localStorage.clear()` |
| Quiz taking | `UserQuestionsPage`: answers saved to `localStorage`; timer = questions × 2 min client-side, **visible timer is commented out**, interval closure reads stale `timeRemaining`, so auto-submit is unreliable |
| Displayed rules | Quiz cards and manual page show 1 min/question, 5 or 2 marks/question; backend uses 5 marks; client timer uses 2 min. **Three inconsistent rule sets** |
| Components | `Question` reused for admin and student (admin shows correct answer); `Sidebar`/`SidebarUser` duplicates; `UserDashboardPage.js` is empty |
| Styling | Bootstrap + reactstrap + Tailwind + per-page CSS |

## 6. How modules communicate

- Frontend → backend: REST JSON only; no shared contract/DTO definitions.
- Backend layers: controller → service interface → repository; scoring bypasses the service layer.
- No events, queues, schedulers, email, file storage or external integrations.

## 7. Tests, build, configuration and deployment

| Item | State |
|---|---|
| Backend tests | 1 `contextLoads` in package `examportalbackend` (stale name); `pom.xml` `mainClass` also points to the non-existent `com.project.examportalbackend.ExamPortalBackendApplication` |
| Frontend tests | CRA default only |
| Profiles / env vars | none; single `application.properties` with secrets |
| Migrations | none |
| CI/CD, Docker, deployment config | none |
| Branches | only `main`; no `devp` / `test` |

## 8. Architectural implications for the multi-tenant target

The current model has no owner or tenant on any entity, so every target feature (colleges, creators, paid quizzes, reports) depends on a new identity and ownership layer first: User + Role (multi-role), Organisation(College)/Department, owner on Quiz/Question/content, and a QuizAttempt/AttemptAnswer model replacing the single `quiz_results` row. This should be introduced through Flyway migrations on top of a baseline, keeping existing ADMIN/USER behaviour working (USER maps to Student/Public participant).
