# Quiz Master: Functionality Matrix

Workload 20261218-0001 · 2026-12-18 · Verified by reading frontend → backend → entity for each row (app not run: MySQL unavailable).
Status: EXISTING · PARTIAL (partially implemented) · MISSING · BROKEN · NEEDS IMPROVEMENT (NI).
Class (for the generic quiz features): Essential / Recommended / Optional.

## A. Core quiz platform (original Phase 3 list)

| Module | Feature | Status | Existing files | Gap | Pri | Class | Recommended fix |
|---|---|---|---|---|---|---|---|
| Auth | Register | NI | `AuthController`, `RegisterPage.js` | Entity binding (BUG-06), no validation, confirm-password not checked | Critical | Essential | RegisterRequest DTO + `@Valid` |
| Auth | Login / logout | NI | `AuthController`, `LoginPage.js`, `Header.js` | Hash in response; logout client-only; token in localStorage | High | Essential | DTO; token expiry handling |
| Auth | JWT | NI | `JwtUtil`, `JwtRequestFilter` | Hard-coded weak key, jjwt 0.9.1, 10 h, no refresh | Critical | Essential | Env secret, jjwt 0.12, refresh token |
| Auth | Forgot / reset password, email verification | MISSING | — | No email infra | High | Essential | Token table + email |
| Auth | Profile view / edit | PARTIAL | `UserProfilePage.js`, `AdminProfilePage.js` | View from localStorage only; no edit API | Medium | Essential | `GET/PUT /api/me` |
| Auth | RBAC | PARTIAL | `SecurityConfig` | Only USER/ADMIN, URL rules, no ownership, FE no guards | Critical | Essential | New role model + method security |
| Auth | Admin / Creator / Student roles | MISSING | — | Only 2 roles | High | Essential | See Module 8 |
| Auth | Activate / deactivate account | PARTIAL | `User.isActive` | Field honoured at login; no API/UI | Medium | Essential | Admin user API |
| Quiz | Create / update / delete | NI | `QuizController`, `AdminAddQuiz.js`, `AdminUpdateQuiz.js` | PUT ignores path id; cascade deletes results | High | Essential | DTO, soft delete |
| Quiz | Publish / unpublish / draft | BROKEN | `Quiz.iActive`, `AdminAddQuiz.js` | Flag likely not bound (BUG-23), never enforced (BUG-09) | High | Essential | Status state machine DRAFT→PUBLISHED→ARCHIVED |
| Quiz | Title, description | EXISTING | `Quiz` | — | — | Essential | — |
| Quiz | Category | EXISTING | `Category` | Subjects / sub-categories missing | Medium | Essential | parent_id |
| Quiz | Difficulty, visibility, instructions, start/end dates, time limit, max attempts, pass marks, random selection | MISSING | — | Not in schema; UI hard-codes | High | Essential (random: Recommended) | Quiz settings columns |
| Question | Single-choice MCQ (4 fixed options) | NI | `Question`, `AdminAddQuestionsPage.js` | Fixed 4 columns; answer stored as `"option1"` | Medium | Essential | `question_option` table |
| Question | Multi-select, True/False, fill-blank, short answer, matching | MISSING | — | | Medium | Recommended (T/F, multi Essential) | Question type enum |
| Question | Image question | PARTIAL | `Question.image` | Column exists; no upload, not rendered for students | Low | Recommended | File storage |
| Question | Code question | MISSING | — | | Low | Optional | — |
| Question | Question bank, marks, negative marks, explanation | MISSING | — | Questions belong to exactly one quiz | High | Essential | Bank + quiz_question link |
| Question | Import / export, CSV/Excel bulk upload | MISSING | — | | Medium | Recommended | CSV import endpoint |
| Exam | Instructions page | PARTIAL | `UserQuizManualPage.js` | Static, wrong text (BUG-21) | Medium | Essential | From quiz config |
| Exam | Timer + auto-submit | BROKEN | `UserQuestionsPage.js` | BUG-18/19; client-only | High | Essential | Server deadline |
| Exam | Auto-save answers | PARTIAL | `Question.js` (localStorage) | Not server-side; leaks across quizzes (BUG-20) | High | Essential | Attempt answers API |
| Exam | Prev/next, palette, mark for review, unanswered tracking | MISSING | — | All questions on one page | Medium | Recommended | UI |
| Exam | Submit confirmation | EXISTING | `UserQuestionsPage.js` (swal) | — | — | Essential | — |
| Exam | Duplicate submission prevention, attempt tracking, resume, server time validation | MISSING | — | BUG-08 | High | Essential | QuizAttempt state machine |
| Exam | Randomised questions/options | MISSING | — | | Medium | Recommended | Per-attempt order |
| Result | Auto evaluation | NI | `QuizResultController` | BUG-07; logic in controller | High | Essential | ScoringService |
| Result | Manual evaluation | MISSING | — | | Medium | Recommended | — |
| Result | Total / obtained / %, correct, incorrect, unattempted, pass/fail, time taken | PARTIAL | `QuizResult` | Only obtained marks + string datetime | High | Essential | Result columns |
| Result | Answer review, explanations, publication settings | MISSING | — | | Medium | Essential | After submit only |
| Student dash | Available quizzes | PARTIAL | `UserQuizzesPage.js` | Shows inactive quizzes | High | Essential | — |
| Student dash | Upcoming / completed / pending, history, avg/high, stats, category-wise | PARTIAL | `UserQuizResultPage.js` | Plain result list only; `UserDashboardPage.js` empty | Medium | Essential | Stats API |
| Admin dash | Totals, recent activity, analytics | MISSING | `AdminProfilePage.js` (profile only) | | Medium | Essential | Stats API |
| Admin dash | User management | MISSING | — | | High | Essential | Admin users API |
| Admin dash | Quiz / category management | EXISTING (NI) | admin pages | See bugs | — | Essential | — |
| Admin dash | All results | PARTIAL | `AdminQuizResultPage.js` | Shows userId not name; no filters/pagination | Medium | Essential | — |
| Creator dash | All features | MISSING | — | No creator role | High | Essential | Phase 5 |
| Advanced | Leaderboard | MISSING | | | Low | Optional | — |
| Advanced | Certificates | MISSING | | | Medium | Recommended | PDF |
| Advanced | Scheduling, private/invite quizzes, shareable links | MISSING | | | High | Essential (target model) | — |
| Advanced | Email / result notifications | MISSING | | | High | Essential | Phase 10 |
| Advanced | Tab-switch detection, full-screen mode | MISSING | | | Low | Optional | — |
| Advanced | Bulk user import, CSV/Excel results export, analytics | MISSING | | | Medium | Recommended | — |
| Advanced | Multi-language | MISSING | | | Low | Optional / Future | — |

## B. Multi-tenant requirements (Modules 1–9)

| Module | Feature | Status | Existing files | Gap | Pri | Recommended fix |
|---|---|---|---|---|---|---|
| 1 Platform admin | Admin login | NI | `AuthController` | Shares USER login; no first-admin bootstrap | High | Seed via env |
| 1 | Admin dashboard (all 15 metrics) | MISSING | — | No stats | Medium | Stats API after data model |
| 1 | Manage colleges, creators, teachers, students, users/roles, departments | MISSING | — | No entities | Critical | Phase 3–5 |
| 1 | Manage categories | EXISTING (NI) | `CategoryController` | No subjects/subcategories | Medium | parent_id |
| 1 | Manage all quizzes, public/private | PARTIAL | `QuizController` | No visibility/owner | High | — |
| 1 | Tutorials, blogs, notes | MISSING | — | | Medium | Phase 12 |
| 1 | Subscriptions, payments, earnings, commissions, refunds | MISSING | — | | High | Phase 11 |
| 1 | Email templates, platform settings | MISSING | — | | Medium | Phase 10 / settings table |
| 1 | Reports & analytics | MISSING | — | | Medium | Phase 13 |
| 1 | Activate/deactivate/suspend | PARTIAL | `User.isActive` | No API, no "suspended" state | Medium | Account status enum |
| 1 | Activity / audit log | MISSING | — | | High | `audit_log` table |
| 2 College | College entity, college admin, profile | MISSING | — | | Critical | `organisation` table |
| 2 | Departments; assign teachers/students | MISSING | — | | Critical | `department`, `membership` |
| 2 | College quizzes, assign to dept/student, schedule | MISSING | — | | High | `quiz_assignment` |
| 2 | Monitor attempts; dept/teacher/student results; reports; report cards; email results | MISSING | — | | High | Phases 9–13 |
| 2 | Teacher: own quizzes, banks, pass marks, negative marks, evaluation, publish results | MISSING | — | No ownership | High | Phases 6–9 |
| 2 | Teacher: tutorials, PDF notes, blogs | MISSING | — | | Medium | Phase 12 |
| 2 | Student: login, profile, assigned/upcoming/completed exams, results | PARTIAL | user pages | Generic USER only; no assignment | High | — |
| 2 | Student: result card / certificate download | MISSING | — | "PDF" promised in UI but absent | High | Phase 9–10 |
| 2 | Tenant isolation | MISSING | — | No tenant column anywhere | Critical | Phase 3 |
| 3 Creator | Independent creator account, quizzes, banks, settings, paid/free | MISSING | — | | High | Phase 5–6 |
| 3 | Public landing page `/quiz/{creator}/{slug}`, SEO | MISSING | — | CRA SPA (no SSR) | High | Phase 7 (pre-render / SSR decision) |
| 3 | Participants, results, reports, earnings, payout details | MISSING | — | | High | Phases 9, 11 |
| 4 Payments | Gateway, UPI/cards/netbanking, verification, webhooks, idempotency, refunds, receipts | MISSING | — | | High | Phase 11 (recommend Razorpay + Route) |
| 4 | Commission, creator earnings, settlements | MISSING | — | | High | Phase 11 |
| 4 | Subscriptions | MISSING | — | | Low | Defer; per-quiz payments first |
| 5 Results | Result card fields, PDF, print, verification ID | MISSING (only obtained marks stored) | `QuizResult` | | High | Phase 9 |
| 5 | Role-level reports, PDF/Excel/CSV export, filters | MISSING | — | | Medium | Phase 13 |
| 6 Email | All account/exam/payment/LMS emails, templates, retry, status, de-dup, async | MISSING | — | No mail dependency | High | Phase 10 (outbox table + async sender) |
| 7 LMS | Categories/subcategories | PARTIAL | `Category` | Single level, quiz-only | Medium | Shared category tree |
| 7 | Tutorials, blogs (rich text, SEO), PDF notes (upload, stats, visibility) | MISSING | — | No file storage | Medium | Phase 12 (local dev / S3 prod) |
| 8 Multi-tenant | Entities User…Certificate | MISSING except User, Role, Quiz, Question, Category, QuizResult (partial) | `models/` | | Critical | DATABASE_AUDIT target schema |
| 8 | Ownership checks on every API, audit trail, no duplicate accounts for multi-role | MISSING | — | | Critical | Phase 2–3 |
| 9 Public site | Home, explore, quiz details, learning pages, registration, pricing, legal pages | MISSING | — | Only login/register | Medium | Phase 7 / 12 |

**Summary:** EXISTING 3 (with issues) · PARTIAL 16 · BROKEN 2 · NEEDS IMPROVEMENT 6 · everything else MISSING. Nothing in Modules 2–9 exists.
