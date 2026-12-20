# Quiz Master: Implementation Roadmap

Workload 20261218-0001 · 2026-12-18. Merges the generic roadmap (Phases 0–10) with the multi-tenant requirements (Phases 0–15). Ordered by security → data model → engine → money.
Each phase = one workload ID, one feature branch, merged to local `devp` after its tests pass. One build agent at a time.

## Overview

| Phase | Name | Depends on | Model / effort | Est. effort | Needs owner input |
|---|---|---|---|---|---|
| 0 | Understanding & audit | — | Opus / low | done | — |
| 1 | Critical security & stability | 0 | Opus / low (security) | 0.5–1 day | Rotate DB password; MySQL for tests |
| 2 | Platform foundation: Flyway, Boot 3, DTO/error/pagination standards | 1 | Opus / low (cross-cutting) | 2–3 days | DB backup before baseline |
| 3 | Identity, roles, multi-tenant orgs & departments | 2 | Opus / low design → Sonnet / medium build | 4–6 days | Confirm role list |
| 4 | Teacher & student management | 3 | Sonnet / medium | 3–4 days | — |
| 5 | Individual creators | 3 | Sonnet / medium | 2–3 days | — |
| 6 | Quiz & question management (bank, types, settings, publish state machine) | 3 | Sonnet / medium | 5–7 days | — |
| 7 | Public quiz landing pages & public site | 5, 6 | Sonnet / medium | 4–5 days | SEO approach (pre-render recommended) |
| 8 | Examination engine (attempts, server timer, palette, resume) | 6 | Opus / low (integrity-critical) | 5–7 days | — |
| 9 | Results & report cards (PDF, verification id) | 8 | Sonnet / medium | 3–4 days | Logo, grading scheme |
| 10 | Email & notifications (outbox, async, templates) | 9 | Sonnet / medium | 3 days | SMTP/provider account |
| 11 | Payments & creator monetisation (Razorpay + Route) | 5, 7, 8 | Opus / low | 6–8 days | Razorpay account + KYC, test keys, commission %, CA/legal sign-off on GST/TDS |
| 12 | LMS: tutorials, blogs, PDF notes, file storage | 3 | Sonnet / medium | 5–6 days | Storage provider for prod |
| 13 | Dashboards, reports, exports | 9, 11, 12 | Sonnet / medium | 4–5 days | — |
| 14 | Security, integration, performance testing | all | Opus / low review + Sonnet / medium tests | 3–4 days | — |
| 15 | Deployment & monitoring (Docker, CI, profiles) | 14 | Opus / low | 2–3 days | Hosting choice, domain, `test` env |

## Phase details

### Phase 1: Critical security & stability
- **Objective:** close the five critical holes without changing business rules.
- **Issues:** BUG-01..06, 17, 30; SEC-01..06, 11.
- **Backend:** env-based DB/JWT config (`application.properties` uses `${...}`, `.env.example`); JWT secret ≥ 32 bytes enforced at startup; `RegisterRequest`/`UserResponse`/`LoginResponse` DTOs (no hash, no id binding); student-safe question DTO (no `answer`) for non-ADMIN; results endpoints use authenticated principal (keep `userId` param accepted but ignored for USER, so the frontend keeps working); central CORS allow-list; fix `pom.xml` mainClass and test package.
- **Frontend:** none required (backward compatible); admin still receives answers.
- **DB:** none.
- **Tests:** unit tests for DTO mapping, scoring-ownership, JWT secret validation; MockMvc: USER question response has no `answer`; USER cannot read other user's results.
- **Acceptance / DoD:** tests green; app starts with env vars only; no secret in repo; grep of API responses shows no `password`/`answer` for USER.
- **Risks:** existing tokens invalidated; frontend reads `user.roles[].roleName` (kept in DTO).

### Phase 2: Platform foundation
- Flyway `V1__baseline.sql` from current schema, `baseline-on-migrate`, `ddl-auto=validate`; Spring Boot 3.3 / jakarta; jjwt 0.12; global `@RestControllerAdvice` with `{error:{code,message,fields}}`; `@Valid` DTOs everywhere; cursor pagination helper; SLF4J logging; `@Transactional` services; constructor injection; fix PUT/DELETE semantics (BUG-11/12/13); soft-delete for categories/quizzes (BUG-14); remove cascades (BUG-15); count questions by query (BUG-10).
- **Tests:** Testcontainers MySQL integration tests; migration test on empty DB and on a copy of current DB.
- **Risk:** Boot 3 upgrade touches every file: run as its own commit.

### Phase 3: Identity & multi-tenancy
- **Tables:** `organisation(id, type COLLEGE|INDIVIDUAL|PLATFORM, name, slug, status)`, `department(id, organisation_id, name)`, `membership(user_id, organisation_id, department_id NULL, role, status)` unique(user, org, dept, role); roles: PLATFORM_ADMIN, COLLEGE_ADMIN, TEACHER, STUDENT, CREATOR, PARTICIPANT. Existing ADMIN → PLATFORM_ADMIN, USER → PARTICIPANT (migration, no data loss).
- **Backend:** `TenantContext` from JWT (active org); `@PreAuthorize` + service ownership checks; `audit_log` table; admin APIs for organisations/departments/users (activate/suspend).
- **Frontend:** role-based route guards, org switcher, admin org/department screens (reuse list/form components).
- **Tests:** cross-tenant access matrix (each role × each foreign resource → 403/404).

### Phase 4: Teacher & student management
College admin CRUD of teachers/students, department assignment, bulk CSV import, invite emails (stub until Phase 10). Tests: teacher sees only own department students.
**Status 2026-12-18:** add member, approve/reject/suspend/reactivate, department assignment and teacher scoping were delivered early in Phase 3. Phase 4 delivered bulk CSV import with one-time credentials, bulk actions, and invite emails through a real queue (email core pulled forward from Phase 10), plus demo site content (4e). Gap found: edit member details and remove member → piece 4f (specs/PHASE4_SPEC.md §6).

### Phase 5: Individual creators
Self-registration as CREATOR creates personal INDIVIDUAL organisation; creator profile + public slug; payout details placeholder (no bank data stored until Phase 11 via gateway).
**Status 2026-12-18: done.** Creator workspace (instant), profile (photo, bio, subjects, links, qualifications), public page /creator/{slug} with redirects and 30-day rule, admin suspend/reactivate, workspace switcher/chooser, payout placeholder. Also in this workload: 4f member edit/remove, 5e Grid/Table views on every collection page + new quiz card.

### Phase 6: Quiz & question management
`quiz` gets owner org, status (DRAFT/PUBLISHED/ARCHIVED state machine), visibility, difficulty, instructions, start/end, duration, max attempts, pass marks, negative marking, shuffle flags, price; `question` (type, marks, negative marks, explanation, bank) + `question_option`; `quiz_question` link for banks/random selection; `quiz_assignment` (department/student). Data migration from option1–4 columns. CSV import/export.
**Status 2026-12-18: done.** V10/V11; platform org; category tree; 5 question types; shared college bank / private creator bank; question CSV import/export; quiz builder; draft→published→archived with publish checks; visibility; assignments + emails; My exams; exam window + attempt limits; new quiz window with question palette (owner request). Remaining for Phase 8: descriptive/short/multi-choice taking, negative marking applied, autosave/resume.

### Phase 7: Public landing pages & site
**Status 2026-12-18:** public site pages, admin-editable content and demo content delivered in Phases 3–4; remaining here: public quiz pages, explore with real public quizzes, pre-rendered meta.
**Status 2026-12-19: done.** /quiz/{slug} landing pages (unique public slugs + redirects), Explore with real public quizzes, home Featured/Popular/Latest, admin featured screen, creator page quizzes, sign-up-to-start with auto sign-in, server meta + sitemap + robots. Production routing of meta pages → Phase 15.
`/quiz/{creator-slug}/{quiz-slug}`, explore, home, legal pages; public read APIs (no auth, published+public only, no answers); pre-rendered meta tags; responsive.

### Phase 8: Examination engine
**Status 2026-12-19: done.** V13 exam engine: attempts with frozen question snapshot, autosave + resume with server clock, auto-submit job, all 5 types marked (multi-choice all-or-nothing, negative marking), teacher marking + publish (email on publish only), hold results, live monitor, integrity log (full screen, tab/blur, copy/paste/right-click, Print Screen, print, leave page) + watermark. Old results moved to published attempts.
`quiz_attempt` (states NOT_STARTED→IN_PROGRESS→SUBMITTED|EXPIRED→EVALUATED→PUBLISHED; transitions by student, system timer, evaluator), `attempt_answer`, server deadline, autosave API, idempotent submit (unique attempt + version), resume, randomisation per attempt, scheduled expiry job; React: palette, next/prev, mark-for-review, server-synced timer.

### Phase 9: Results & report cards
**Status 2026-12-19: done** (V14; grade scales, photo/logo, result card + PDF + QR, review modes, certificates, public verify, summary + CSV; browser-verified).
**Added 2026-12-18 (coverage check):** certificates (template, issue on pass, verification id).
Result fields per Module 5; manual evaluation for descriptive answers; publication settings; PDF (OpenPDF) result card with verification id + public verify endpoint; answer review after publication.

### Phase 10: Email
**Status 2026-12-19: done** (V15; forgot/reset password, soft email verification, admin templates, exam emails + reminders, PDF attachments, preferences, contact form; browser-verified).
**Status 2026-12-18:** core delivered in Phase 4 (outbox queue, scheduler, retry + fallback, DEV/Gmail/SES/SendGrid, admin log). Remaining here: templates and triggers for every Module 6 event, user notification preferences. **Added 2026-12-18 (coverage check):** forgot password / password reset, email verification, admin-editable email templates, PDF attachments, enable the public contact form.
Spring Mail, `email_template`, `email_outbox` (status, retries, dedupe key), async scheduler; all Module 6 events emitted as domain events after commit.

### Phase 11: Payments & monetisation (+ Cloudflare email)
**Status 2026-12-19: done** (V16; Stripe + DEMO, Connect payouts, commission default + override, admin refunds, earnings, receipts, finance; Cloudflare adapter built, unconfigured; DEMO flow browser-verified; real Stripe run pending owner test keys).
**Owner decision 2026-12-18: Stripe replaces Razorpay.** One `PaymentGateway` interface, chosen at startup:
- **STRIPE** when `STRIPE_SECRET_KEY` + `STRIPE_WEBHOOK_SECRET` are set: Stripe Checkout Session (server-created, price from DB never from the client), webhook `checkout.session.completed` / `charge.refunded` verified with the Stripe signature, idempotency keys, refunds via API. Creator payouts later via Stripe Connect (KYC by Stripe).
- **DEMO** when no Stripe credentials: "Purchase (demo)" completes instantly with no money taken; every demo payment is stored with `gateway=DEMO`, shown with a DEMO badge in the UI and excluded from earnings/settlement reports. A startup warning is logged; DEMO is refused when `APP_ENV=production`.
**Added 2026-12-18 (coverage check):** subscription model evaluation (recommend per-quiz payments first); re-confirm gateway: the requirement lists UPI, cards and netbanking for India, which Stripe India supports only partly.
Common: `payment` state machine (CREATED → PENDING → PAID | FAILED | CANCELLED; PAID → REFUNDED/PARTIALLY_REFUNDED), `refund`, `creator_earning`, `commission_config`, `settlement` tables, entitlement check before attempt start, receipts by email through the Phase 4 queue, admin financial dashboard. Note: Stripe accounts in India have onboarding restrictions; confirm eligibility before going live. Real payments still need owner legal/tax guidance.

**Cloudflare email provider (moved here from Phase 4 by owner):** add the `CLOUDFLARE` adapter to the Phase 4 email service using the research notes in specs/PHASE4_SPEC.md §2.6 (REST `…/accounts/{id}/email/sending/send`, Bearer token, beta product); needs the owner's sending domain on Cloudflare.

### Phase 12: LMS
**Status 2026-12-19: done** (V17; tutorials, blogs, PDF notes; admin review for public creator content; Public/College/Department visibility; FTS search; SEO pages + sitemap; college staff question images; browser/API verified).
Category tree, tutorials, blogs (rich text sanitised server-side), PDF notes with `StorageService` (local/S3), magic-byte check, size limit, download counter, visibility rules.

### Phase 13: Dashboards, reports, exports
**Status 2026-12-20: DONE** (V18; backend 569, frontend 396 tests; merged to local devp).
**Added 2026-12-18 (coverage check):** platform settings screen, change a user's platform roles, read-only platform-wide views of departments/teachers/students.
Role dashboards (Admin 15 metrics, college, teacher, creator, student); filters; CSV/Excel (Apache POI)/PDF exports; cursor pagination; tenant isolation tests.

### Phase 14: Testing & performance
**Status 2026-12-20: DONE** (V19; backend 660, frontend 434, Playwright 21+1 skip, k6 500 students pass; merged to local devp). Reports: SECURITY_RECHECK.md, DEPENDENCY_SCAN.md, PERFORMANCE_REPORT.md.
Full security regression (SECURITY_AUDIT matrix), load test of submit/autosave, N+1 query review, index review.

### Phase 15: Deployment
**Status 2026-12-20: SKIPPED for now (owner).** Only environment example files made (dev, test, production). The rest waits until deployment is decided.
Dockerfiles, compose for dev, CI pipeline (build, tests, dependency scan), `dev/test/prod` profiles, `devp → test → main` flow, health checks, log aggregation, DB backups.

### Phase 16: Application-level API security (owner request 2026-12-18; starts after Phases 0–15)
Objective: an extra security layer on top of HTTPS for React ↔ Spring Boot calls: hybrid encryption (AES-256-GCM payloads, RSA-OAEP-SHA256/MGF1-SHA256 key wrapping), RSA-PSS-SHA256 signatures (salt 32) on requests and responses, separate RSA key pairs for encryption and signing (3072 preferred), per-device client keys (Web Crypto, non-exportable), key ids, registration, rotation, revocation, replay protection (timestamp window + nonce, atomic set-if-absent with TTL; Redis when present), separate idempotency, versioned canonicalisation, consistent security error codes, docs/security/ (12 documents). Full owner brief kept in specs/PHASE16_BRIEF.md.
Sub-phases (each planned, approved and tested separately): 16.0 security audit + architecture proposal + which endpoints really need it (wait for approval) · 16.1 protocol spec + threat model · 16.2 backend key management/config · 16.3 encryption + signature services · 16.4 client key registration · 16.5 React Web Crypto module (inside existing apiClient) · 16.6 request encryption/verification · 16.7 response encryption/verification · 16.8 replay protection + idempotency · 16.9 auth/RBAC/endpoint integration (webhooks keep gateway signatures; login/refresh/reset unaffected) · 16.10 automated + regression tests, performance measurement · 16.11 production rollout + documentation.
Rules: never replaces HTTPS, existing auth or RBAC; no private keys in Git, DB, React source or browser storage; no silent plaintext downgrade on protected endpoints; feature flag `security.api.enabled` default off until 16.11 (existing behaviour unchanged).
Dependencies: Phases 10 (password reset), 11 (payment webhooks), 14 (security testing baseline), 15 (deployment, HTTPS, Redis). Note: Phase 15 deploys first without this layer; 16.11 rolls it out to the running system.
