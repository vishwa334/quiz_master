# Quiz Master: Project Overview (Phase 1 baseline)

Workload: 20261218-0001 · Date: 2026-12-18 · Branch read: `main` @ `bcc8850` (only branch on remote)

## 1. What the application does today

A single-organisation MCQ practice app with two roles:

| Role | Can do |
|---|---|
| ADMIN | Manage categories, quizzes, questions (4-option MCQ); view all quiz results |
| USER (student) | Register, log in, browse quizzes by category, take a quiz, see own result list |

There is no tenant (college/department), no creator role, no payments, no email, no LMS content, no public landing page.

## 2. Technology stack

| Layer | Technology | Version |
|---|---|---|
| Backend | Spring Boot (web, data-jpa, security, actuator, devtools) | 2.7.3 (end of OSS support) |
| Language | Java | 17 |
| Auth | jjwt | 0.9.1 (legacy API) |
| Database | MySQL (`mysql-connector-java`) | port 3307, schema `exam-portal` |
| Schema management | Hibernate `ddl-auto=update` | **no migrations (no Flyway/Liquibase)** |
| Frontend | React 18 (Create React App 5), Redux + redux-thunk, React Router 6 | |
| UI | react-bootstrap, reactstrap, Bootstrap 5, Tailwind 3, sweetalert, react-toastify | three overlapping UI kits |
| HTTP | axios via CRA dev proxy (`setupProxy.js` → `127.0.0.1:8081`) | |

## 3. Repository layout

```
quiz_master/
├─ README.md
├─ .vscode/                       launch + settings
├─ quiz-master-backend/           Maven, Spring Boot
│  └─ src/main/java/com/project/quizmasterbackend/
│     ├─ configurations/          SecurityConfig, JwtRequestFilter, JwtUtil
│     ├─ controllers/             Auth, Category, Quiz, Question, QuizResult
│     ├─ models/                  JPA entities + LoginRequest/LoginResponse (no DTO package)
│     ├─ repository/              6 Spring Data repositories
│     └─ services/ (+implementation/)  interface + impl per aggregate
│  └─ src/test/java/com/project/examportalbackend/   1 contextLoads test (wrong package)
└─ quiz-master-frontend/          CRA
   └─ src/
      ├─ pages/ (admin/*, users/*, Login, Register)
      ├─ components/ (Header, Sidebar, SidebarUser, Question, Loader, Message, FormContainer)
      ├─ actions/ constants/ reducers/ services/   Redux per domain
      └─ store.js, setupProxy.js
```

Size: 135 tracked files; 41 backend Java files (~770 lines), ~2,550 lines of React pages.

## 4. Baseline verification (run 2026-12-18)

| Check | Result |
|---|---|
| Backend `mvnw -DskipTests package` | PASS: jar built |
| Backend tests | NOT RUN: the only test needs a live MySQL on 3307 |
| Frontend `npm ci` + `npm run build` | PASS: "Compiled with warnings" |
| Frontend tests | NOT RUN (only CRA default `App.test.js`) |
| Run the app end to end | NOT RUN: MySQL is not running on localhost:3307 |

## 5. Critical items found while reading (detail in Phase 2 reports)

| ID | Finding | Status |
|---|---|---|
| P1-C1 | MySQL root password committed in plain text in `application.properties` | Confirmed by reading; **rotate the password**, the value is in git history |
| P1-C2 | JWT signing key is the hard-coded string in `JwtUtil` | Confirmed by reading: anyone with the repo can forge an ADMIN token |
| P1-C3 | `GET /api/question/?quizId=` returns full `Question` entities including `answer` to students | Confirmed by reading; to verify at runtime in Phase 2 |
| P1-C4 | `POST /api/quizResult/submit?userId=` trusts `userId` from the client | Confirmed by reading: a student can submit as another user |
| P1-C5 | Login/register responses serialise the whole `User` entity, including the password hash | Confirmed by reading |

## 6. Baseline against the multi-tenant requirements (Modules 1–9)

From the full file list and source: **none of the following exist**: College, Department, Teacher, Student-as-entity, Individual Creator, Public participant, payments, commissions, settlements, email, PDF/result cards, tutorials, blogs, PDF notes, public landing pages, audit log, platform settings. The feature-by-feature matrix (EXISTING / PARTIAL / MISSING / BROKEN / NEEDS IMPROVEMENT) is produced in Phase 2–3 (`FUNCTIONALITY_CHECKLIST.md`).

## 7. Flyway decision

Required. The schema is created by Hibernate `ddl-auto=update`, which cannot be reviewed, rolled back or reproduced. First database task (roadmap Phase 3 / multi-tenant Phase 2):
1. Back up the existing database; dry run on test.
2. Add Flyway; create `V1__baseline.sql` from the current schema; enable `baseline-on-migrate` for existing databases.
3. Switch `ddl-auto` to `validate`.
4. All later schema changes go through new `V<n>__*.sql` files only; never edit an applied migration.
