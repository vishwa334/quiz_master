# Quiz Master: Gap Analysis

Workload 20261218-0001 · 2026-12-18. Detailed findings live in `BUG_REPORT.md` (BUG-xx), `SECURITY_AUDIT.md` (SEC-xx), `DATABASE_AUDIT.md` (DB-xx), `API_AUDIT.md` (API-xx); feature status in `FUNCTIONALITY_CHECKLIST.md`.

| Cat | Area | Key gaps | References | Worst priority |
|---|---|---|---|---|
| A | Functional gaps | No attempt model, quiz settings, question bank, multi-type questions, dashboards, email, PDF, tenancy, creators, payments, LMS, public site | CHECKLIST A/B | Critical |
| B | Backend errors | Scoring wrong / in controller, PUT ignores path id, null → 500, counter drift, cascade deletes | BUG-07, 10–14 | High |
| C | Frontend errors | Timer/auto-submit broken, answers leak between quizzes, inconsistent rules text, publish flag, no route guards, state mutation | BUG-18–27, 29 | High |
| D | Database design | No migrations, no FKs on result user, string datetimes, cascade ALL, no owner/tenant/attempt tables, no indexes | DB-xx, BUG-14/15 | Critical |
| E | API design | Entities as payloads, no DTO/validation, no error format, no pagination (cursor-based required), CORS `*` | API-xx, BUG-30 | High |
| F | AuthN/AuthZ | Weak JWT key, IDOR on results, mass-assignment on register, only 2 roles, no ownership | BUG-02/04/06, SEC-xx | Critical |
| G | Security | Committed DB password, answer-key exposure, hash in responses, no rate limit | BUG-01/03/05, SEC-xx | Critical |
| H | Performance | EAGER fetch of quiz → all questions + all results on every quiz read; `findAll` without paging | DB-xx | High |
| I | UI/UX | Three UI kits, one-page exam, no palette/review, user id instead of names, misleading instructions | BUG-21, CHECKLIST | Medium |
| J | Code quality | Field injection, no `@Transactional`, `System.out`, duplicate sidebars, empty `UserDashboardPage.js`, stale package names | BUG-17, 28 | Medium |
| K | Business logic | No attempt limits, pass marks, schedule, publish state machine, result publication | CHECKLIST | High |
| L | Tests | 1 context test (needs DB), CRA default test; 0 business-logic tests | TESTING_STRATEGY | High |
| M | Deployment/config | No profiles/env vars, no Docker/CI, Spring Boot 2.7 EOL, CRA dev proxy only | PROJECT_OVERVIEW | High |

## Architecture recommendations (decisions taken for the roadmap)

1. **Keep** Spring Boot + React + MySQL; upgrade to Spring Boot 3.x in Phase 1 stability (2.7 is end-of-life; `javax`→`jakarta`).
2. **Flyway** baseline before any schema change; `ddl-auto=validate`.
3. **DTO layer + global exception handler + uniform envelope** `{data, error, meta}`; cursor pagination.
4. **Identity:** one `user` row, many `user_role` rows scoped to an organisation (`membership(user, org, department, role)`), so a person can be teacher in one college and creator publicly without duplicate accounts.
5. **Tenancy:** shared schema, `organisation_id` on tenant data; individual creators get a personal organisation of type `INDIVIDUAL`, so one ownership rule covers both. Enforced in services via a `TenantContext` + repository filters, never in React.
6. **Exam engine:** `quiz_attempt` (state machine NOT_STARTED→IN_PROGRESS→SUBMITTED/EXPIRED→EVALUATED→PUBLISHED) + `attempt_answer`; server deadline; idempotent submit.
7. **Payments:** Razorpay (UPI/cards/netbanking, webhooks with signature, Route for creator split payouts, KYC handled via linked accounts). One gateway only. Backend verification + webhook is the only source of truth. Requires product-owner account/KYC and legal review (GST on commission, TDS/TCS on e-commerce operators); see roadmap Phase 11 parked items.
8. **Email:** Spring Mail + DB outbox table + async retry; never inside the submit transaction.
9. **Files:** storage interface, local disk in dev, S3-compatible in prod; PDF magic-byte validation and size limits.
10. **Public SEO pages:** CRA cannot server-render; decision deferred to Phase 7 (options: pre-render public routes, or move public pages to Next.js). Recommended: pre-render, smallest change.
