# Requirements coverage: Modules 1–11 vs phases

Last updated 2026-12-19 (Phase 12 close); 2026-12-19 (Phase 11 close); 2026-12-19 (Phase 10 close); 2026-12-19 (Phase 9 close); 2026-12-19 (Phase 8 close); 2026-12-19 (Phase 7 close); 2026-12-18 (Phase 6 close) ; 17:28 IST (Phase 5 close: verified in browser). Checked against the source on branch `feat/20261218-0008-phase5` (Phases 0–5 built) and IMPLEMENTATION_ROADMAP.md. Status per owner's scale: EXISTING / PARTIALLY IMPLEMENTED / MISSING / BROKEN / NEEDS IMPROVEMENT. "Phase" = where it was built or is planned. **NEW** = was not assigned to any phase before this check; now assigned.

## Module 1: Platform administration
| # | Feature | Status | Phase | Note |
|---|---|---|---|---|
| 1 | Admin login | EXISTING | 1–3 | |
| 2 | Admin dashboard | EXISTING | 3 → 13 | Full 15-metric platform dashboard with charts (13) |
| 3 | Manage colleges | EXISTING | 3 | Create, approve, reject, suspend, reactivate |
| 4 | Manage individual creators | EXISTING | 5 | List, suspend, reactivate |
| 5 | Manage teachers (platform-wide) | EXISTING | 3 → 13 | Users list + college detail; read-only platform list /admin/teachers (13, AdminDirectoryController) |
| 6 | Manage students (platform-wide) | EXISTING | 3 → 13 | Read-only platform list /admin/students (13) |
| 7 | Manage users and roles | EXISTING | 3 → 13 | Users list, suspend/reactivate; platform role change with own/last-admin safeguards (13) |
| 8 | Manage departments (platform view) | EXISTING | 3 → 13 | College admins manage; read-only platform view /admin/departments (13) |
| 9 | Categories and subjects | EXISTING | 6, 12 | Subject → subcategory tree, admin-managed (Phase 6); LMS reuse in 12 |
| 10 | Manage all quizzes | EXISTING | 6 | Owner org, draft/published/archived, admin read-only view of every quiz |
| 11 | Public/private quizzes | EXISTING | 6, 7 | Visibility enforced (6); public landing pages, Explore, featured admin (7) |
| 12 | Tutorials, blogs, notes | EXISTING | 12 | Studio, review, visibility, public /learn pages |
| 13 | Subscriptions and payments | EXISTING | 11 | Subscription model evaluation **NEW** in 11 |
| 14 | Creator earnings and commissions | EXISTING | 11 | |
| 15 | Refunds and transactions | EXISTING | 11 | |
| 16 | Email templates and notifications | EXISTING | 4 → 10 | Admin-editable templates with preview, notification preferences, email log/retry (10) |
| 17 | Platform settings | EXISTING | 13 | /admin/platform-settings: sender, commission default, feature switches |
| 18 | Reports and analytics | EXISTING | 13 | 11 reports, role-scoped, cursor-paged |
| 19 | Activate/deactivate/suspend accounts | EXISTING | 3, 5 | Users, colleges, creators |
| 20 | Platform activity logs | EXISTING | 3 | Audit log with filters |
| D | Dashboard metrics (15 listed) | EXISTING | 13 | Needs quizzes/attempts/payments data from 6, 8, 11 |
| — | Monitor without touching tenant data | EXISTING | 3 | Platform admin has no college role; read-only views |

## Module 2: College / institution
| Feature | Status | Phase | Note |
|---|---|---|---|
| College → departments → teachers/students hierarchy | EXISTING | 3 | Teacher many departments, student one |
| College admin per college | EXISTING | 3 | |
| College profile, departments, teachers, students, assignments | EXISTING | 3, 4, 4f | Incl. CSV import, bulk, edit, remove |
| Create/manage college quizzes; assign to departments/students | EXISTING | 6 | Builder + assignments + emails |
| Schedule examinations, monitor attempts | EXISTING | 6, 8 | Exam window + limits (6); attempts list, live monitor, integrity log (8) |
| Department/teacher/student-wise results, download reports | EXISTING | 13 | results-by-department/teacher, student-history; CSV/Excel/PDF |
| Report cards; send results by email | EXISTING | 9, 10 | Result email carries the PDF + link |
| Teacher: quizzes, question banks, time limit, pass marks, negative marking | EXISTING | 6, 8 | Negative marking applied by the exam engine (8, browser-verified) |
| Teacher: view attempts, evaluate descriptive, publish results, result cards, PDF | EXISTING | 8, 9 | View, mark, publish (8); result card + PDF, staff preview, results summary, CSV, certificates (9, browser-verified) |
| Teacher: tutorials, PDF notes, blogs, category-wise | EXISTING | 12 | Department-limited |
| Teacher isolation (other college, unassigned students) | EXISTING | 3, 6 | Tested incl. quizzes and assignment scope |
| Student: login, profile | EXISTING | 3 | |
| Student: assigned/upcoming/completed exams, attempt | EXISTING | 6, 8 | All 5 question types, autosave, resume, integrity guards (8) |
| Student: results, performance history | EXISTING | 9, 13 | Result card, PDF, answer review, certificates (9); performance analytics in 13 |
| Student: result cards, certificates | EXISTING | 9 | Result card + PDF, certificates, /verify |
| Student: LMS view/download | EXISTING | 12 | Learning feed + downloads (browser/API verified on dev) |
| Student: exam notification emails | EXISTING | 10 | |
| Students see only own results | EXISTING | 1 | Tested |

## Module 3: Individual creator + public landing page
| Feature | Status | Phase |
|---|---|---|
| Independent account, no college | EXISTING | 5 |
| Quizzes, questions, banks, difficulty, duration, attempts, pass marks | EXISTING | 6 |
| Paid or free quizzes | EXISTING | 6, 11 |
| Publish publicly, share link, landing page `/quiz/{quiz}` (owner choice) with all listed fields, SEO | EXISTING | 7 (browser-verified; production proxy routing for meta pages in 15) |
| Participants, attempts, results, reports, report cards | EXISTING | Attempts + results (8); report cards, summary, CSV, student history (9); reports 13 |
| Earnings reports, payment details | EXISTING | 11 |
| Public creator profile page | EXISTING | 5 (extra, not in brief) |
| Paid: pay before attempt; free: registration/attempt rules | EXISTING | 7, 11 | Paid start refused with 409 PAYMENT_REQUIRED until paid (11); real Stripe test run needs owner keys |

## Module 4: Payments and monetisation
| Feature | Status | Phase | Note |
|---|---|---|---|
| Paid quiz workflow (11 steps) | EXISTING | 6, 7, 8, 11 | Quiz, landing page, attempt and result steps exist; payment in 11 |
| Gateway for India | DECIDED | 11 | Owner chose **Stripe + demo fallback**. ⚠ Stripe India: UPI/netbanking support and onboarding are restricted — brief asked for UPI, cards, netbanking. Re-confirm before Phase 11 (Razorpay/Cashfree support all three natively). |
| Status, history, failed, refunds, transaction ids, receipts | EXISTING | 11 | |
| Webhook verification, idempotency, duplicate prevention, backend verification | EXISTING | 11 | Designed in roadmap |
| Configurable commission, earnings, settlements, refund deductions, dashboards | EXISTING | 11, 13 | |
| Marketplace/split payouts, KYC, tax analysis | PARTIALLY | 11 | Stripe Connect payouts + hosted KYC built (11); tax/GST invoicing waits for owner legal/tax input; real Stripe run needs keys |
| Subscription model evaluation | EXISTING (decision) | 11 | Recommend start with per-quiz payments only |

## Module 5: Results, report cards, analytics
| Feature | Status | Phase | Note |
|---|---|---|---|
| Accurate calculation and storage | EXISTING | 8 (9 shows it) | Per-question marks, negative marking, correct/wrong/unattempted/pending counts, time taken, frozen question snapshot (8) |
| Result card with all 20 fields, preview, PDF, print, verification id | EXISTING | 9, 14 | Grade scale, photo/logo, PDF (Hindi-shaped 14), verification code; real logo file from owner |
| Reports per role (admin, college, teacher, creator) | EXISTING | 13 | Tenant-isolation matrix tests |
| PDF / Excel / CSV export with 9 filters | EXISTING | 13 | CSV export pattern EXISTING (imports) |

## Module 6: Email and notifications
| Feature | Status | Phase | Note |
|---|---|---|---|
| Async queue, retry, failure logging, delivery status, dedupe, configurable sender, never blocks business action | EXISTING | 4 | Real providers need owner credentials |
| Reusable templates with dynamic data | EXISTING | 4, 10 | All events templated; admin-editable with preview, history, reset (10) |
| Welcome, account activation | EXISTING | 4, 5, 10 | Invite, creator welcome, email verification (10) |
| **Email verification** | EXISTING | 10 | Soft by default; admin can require before attempts |
| **Password reset (forgot password)** | EXISTING | 10 | Hashed single-use 60-min token, rate limited, browser-verified on dev |
| Exam events (assigned, reminder, scheduled, cancelled, attempt, result) | EXISTING | 10 | Reminders 24 h + 1 h; non-critical opt-out per user |
| Payment events, receipts | EXISTING | 11 | |
| LMS events | EXISTING | 12 | Submitted/approved/rejected/taken-down emails |
| PDF attachments (result card, receipt) | EXISTING | 10, 11 | Result card + certificate attached (10); payment receipt in 11 |

## Module 7: LMS
EXISTING (Phase 12, 2026-12-19) — was all MISSING: categories/subcategories (admin), tutorials (all fields), blogs (rich text, SEO URLs, draft/publish, visibility, search), PDF notes (upload, thumbnail, visibility, download stats, replace, unpublish), per-role permissions, secure storage (local dev, S3 prod), magic-byte checks. Image upload checks and StorageService EXISTING (Phase 3) and will be reused.

## Module 8: Multi-tenant database and authorisation
| Requirement | Status | Phase |
|---|---|---|
| 1 College isolation | EXISTING | 3 (tested) |
| 2 Teachers only authorised students | EXISTING | 3 (tested) |
| 3 Students only own results | EXISTING | 1 (tested) |
| 4 Creators isolated from each other | EXISTING | 5, 6 (media, questions, quizzes tested) |
| 5 Enforced in Spring Boot | EXISTING | 3 |
| 6 Ownership checks every API | EXISTING for built APIs | each phase |
| 7 DB constraints | EXISTING | 2–5 (FKs, uniques, CHECKs) |
| 8 One user, many roles | EXISTING | 3, 5 |
| 9 Audit trail admin + financial | EXISTING admin; financial in 11 | 3, 11 |
| Entities: User, Role, College, Department, membership (teacher/student/creator) | EXISTING | 3, 5 |
| Quiz, Question, Option (6); QuizAttempt, AttemptAnswer, AttemptEvent (8); Result card, Certificate, GradeScale (9) | EXISTING | 9 |
| Tutorial, Blog, LearningNote | EXISTING | 12 |
| Payment, Transaction, Refund, CreatorEarning, Commission, Settlement | EXISTING | 11 |
| EmailNotification | EXISTING (email_outbox) | 4 |
| Certificate | EXISTING | 9 |

## Module 9: Public website
| Page / block | Status | Phase |
|---|---|---|
| Home, About, Explore, Become a creator, College registration, Individual registration, Login, Pricing, Contact, Terms, Privacy, Refund | EXISTING | 3, 4e, 5 (admin-editable) |
| Public quiz details | EXISTING | 7 |
| Learning resources, Tutorials, Blogs, PDF notes pages | EXISTING | 12 |
| Home: featured/popular/latest quizzes | EXISTING | 7 |
| Home: learning categories, latest tutorials/blogs, popular notes | EXISTING | 12 |
| CTAs for college and creator registration | EXISTING | 3 |
| Responsive, SEO | EXISTING | 3 → 7, 12 | Server-rendered meta pages, sitemap, robots (7, 12); 375 px checked each phase |
| Contact form | EXISTING | 10 | Public form to admin inbox, rate limited, admin switch |

## Module 10: Audit and checklist
| Item | Status | Note |
|---|---|---|
| Functionality matrix (Module, Feature, Status, Files, Gap, Priority, Fix) | NEEDS IMPROVEMENT | FUNCTIONALITY_CHECKLIST.md was made in Phase 0 and is now out of date; this file is the current status. **NEW**: refresh FUNCTIONALITY_CHECKLIST with file paths at every phase close |
| End-to-end verification (frontend → backend → DB) | EXISTING practice | Each phase: tests + real DB + browser |

## Module 11: Phase-wise roadmap
| Item | Status | Note |
|---|---|---|
| Phases 0–15 in suggested order | EXISTING | Roadmap follows it (email core and public site pulled forward) |
| Per phase: objective, business req., DB, backend, frontend, APIs, security, tests, acceptance, risks, dependencies, DoD | EXISTING | Frozen spec per phase: specs/PHASE3–14_SPEC.md; Phase 15 skipped by owner; Phase 16 brief + 16.0 proposal |
| Wait for approval, one phase at a time, test before done | EXISTING | Followed |

## Gaps that had no phase (now assigned)
| Gap | Assigned to |
|---|---|
| Forgot password / password reset | Done in Phase 10 |
| Email verification | Done in Phase 10 |
| Certificates | Done in Phase 9 (manual issue, revoke, verify code) |
| Platform settings screen | Phase 13 — DONE |
| Admin-editable email templates | Done in Phase 10 |
| Change platform roles of a user | Phase 13 — DONE (own-admin and last-admin safeguards) |
| Platform-wide read-only department/teacher/student views | Phase 13 — DONE |
| Subscription model evaluation | Done in Phase 11: per-quiz payments only for now |
| Email attachments (PDF) | Done in Phase 10 |
| Contact form enable | Done in Phase 10 |
| Payment gateway re-check (Stripe vs UPI requirement) | Decided 2026-12-19: Stripe + demo |
| Functionality checklist refresh each phase | Every phase close |

## Key principles check (owner, 2026-12-18)
| # | Principle | Status | Evidence / plan |
|---|---|---|---|
| 1 | One user, multiple roles | FULFILLED | One `users` row + `membership` per org/role (Phase 3); teacher can also become a creator, avatar switcher + workspace chooser (Phase 5); tested in CreatorIntegrationTest |
| 2 | College isolation | FULFILLED for built data (students, members, departments, imports, emails, audit) | TenantContext + org-scoped queries, other-college ids → 404, isolation tests (Phases 3–4). Private quizzes isolated by owner org since Phase 6 (tested); attempts/results isolation in 8–9 |
| 3 | Individual independence | FULFILLED | Creator = own INDIVIDUAL workspace, no college/department (Phase 5) |
| 4 | Financial accuracy (separate payments, commissions, earnings, refunds, payouts) | EXISTING (Phase 11) | Phase 11: separate `payment`, `refund`, `creator_earning`, `commission_config`, `settlement` tables; demo payments flagged and excluded from earnings |
| 5 | Result integrity (cards from verified, finalised records) | EXISTING (Phase 9) | Phase 8 attempt state machine (SUBMITTED → EVALUATED → PUBLISHED); Phase 9 cards only from PUBLISHED results + verification id. Today's legacy scoring is server-side and owner-bound (Phase 1) but has no finalise step |
| 6 | Content ownership (teacher notes) | EXISTING (Phase 12) | Ownership model exists for media (owner organisation, creators isolated, Phase 5); notes ownership + visibility rules in Phase 12 |
| 7 | Email reliability | FULFILLED | Background scheduler, retries with backoff, backup provider, dedupe, never blocks the action (Phase 4) |
| 8 | Public access rules for quizzes and learning materials | EXISTING | Quizzes (6–7) and learning (12: visibility Public/College/Department, admin review for public, private covers behind a checked endpoint, 13) |
| B | Payments go to the platform's gateway first; commissions/payouts from verified transactions; settlement per gateway model and law | AGREED, PLANNED | Phase 11 design: platform-owned gateway account, webhook-verified payments only, earnings computed from verified records, payouts via the gateway's supported marketplace product (Stripe Connect, or Razorpay Route if the gateway changes) after KYC/tax sign-off |

## Owner additions
| Date | Requirement | Phase |
|---|---|---|
| 2026-12-18 | Modern quiz window with question palette (green answered, yellow opened, red skipped, purple review, grey not opened), timer, progress, review-before-submit | DONE in 6 (browser-verified); 8 adds new types, autosave, resume |
| 2026-12-18 | Application-level API security: RSA + AES-256-GCM hybrid encryption, RSA-PSS signatures, client key management, replay protection, docs/security (owner master prompt) | 16 (new, after all existing phases) |
| 2026-12-18 | Question images for college teachers/admins (only creators and platform admin have media storage today) | 12 (with LMS file storage) |
| 2026-12-19 | Production: route /quiz/*, /creator/*, /explore, /sitemap.xml, /robots.txt to the backend meta pages; set public base URL and default share image | 15 |

| Gap (Phase 9) | Real Quiz Master logo file for PDFs/cards (indigo QM mark used); PDF fonts for non-Latin names (DONE in 14); public base URL + proxy-aware rate limit for /verify | OPEN | Logo: owner; fonts + URL/proxy: Phase 15 |
| Gap (Phase 10) | Self-service change of own email address (re-verification exists only via college-admin member edit); queue-after-commit for emails (currently in-transaction outbox) | CLOSED: change email (13); mail after commit everywhere (14) | Phase 13/14 | → 14
| Gap (Phase 11) | Real Stripe test-mode run (checkout, webhook, refund, Connect) not yet executed — needs owner test keys; tax/GST invoicing + legal review; dashboards in 13 | OPEN | Owner keys; 13; 15 |
| Gap (Phase 12) | Cover image removal endpoint; admin site-content switch for home learning rows (schema has no `learning` section; rows shown by default); cover URLs of college-only items reachable by exact key | CLOSED in 13 (remove cover, home rows switch, visibility-checked cover endpoint) | Phase 13/14 |

| Gap (Phase 13) | PDF exports print non-Latin characters as "?" (needs embedded Unicode font); report filters not bookmarkable; ID number boxes instead of pickers for college/teacher/quiz/student filters; export-ready email cannot be switched off; new time indexes not checked with EXPLAIN on large data | CLOSED in 14 (Hindi-shaped PDFs, URL filters, name pickers, EXPLAIN + V19 indexes); export-ready email stays critical by design | Owner decision; 14 (indexes) |
| Gap (Phase 14) | Spring Framework 6.2 advisories (fix needs Boot 4); 15 build-tool advisories in Create React App; httpOnly cookie for the sign-in token; optional exam fast-save profile; background-export E2E needs a special backend flag; Hindi shaping depends on the server JDK | OPEN | Phase 15 / owner decisions |
| Gap (Phase 15) | Deployment deferred by owner: Docker images, CI pipeline, hosting, HTTPS, monitoring, DB backups, production base URL. Environment example files done | DEFERRED | Owner decides when to deploy |
