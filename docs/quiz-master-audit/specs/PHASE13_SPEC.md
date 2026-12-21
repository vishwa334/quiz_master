# Phase 13 spec: Dashboards, reports, exports (frozen 2026-12-19, workload 20261219-0016)

Never remove existing behaviour; new restrictions are admin settings defaulting to current behaviour. Dates YYYY-MM-DD (India time for ranges). Cursor pagination. RBAC + tenant isolation on every API/screen. Every admin change audited.

## Owner decisions
- Dashboards **live with ~5 min cache** per (dashboard, scope, filters); `?refresh=true` bypasses (rate limited). No snapshot tables.
- Exports **CSV + Excel (Apache POI, streaming SXSSF) + PDF (OpenPDF)** for every report. Small exports (≤ 5,000 rows) stream directly; larger ones run as **background jobs** (`export_job`), downloadable for 7 days, email when ready (Phase 10 queue).
- **Platform role changes** allowed with safeguards: reason required; cannot remove own ADMIN role; cannot remove the last active ADMIN; audited; user emailed (critical).
- **Close gaps** from Phases 10 and 12: self-service change of own email (re-verification; old address notified), learning cover removal, admin switch to hide home learning rows, college-only cover images served only through a visibility-checked endpoint.

## Coverage rows pulled in
Admin dashboard (#2) + Dashboard metrics D (15); manage teachers/students platform-wide (#5, #6) read-only drill-down; manage users and roles (#7) platform role change; departments platform view (#8); platform settings (#17); reports and analytics (#18); department/teacher/student-wise results + download reports; student performance history; commission/earnings dashboards; reports per role; PDF/Excel/CSV export with 9 filters; gaps Phase 10 + Phase 12.

## 1. Metrics
- **Platform admin (15):** colleges (active/pending), creators, teachers, students, total users, quizzes (draft/published/archived), public quizzes, attempts (period), average score %, pass rate, paid sales (gross, real only), platform commission, refunds, learning items (published), emails sent/failed (period); plus trends (attempts per day, sales per day, sign-ups per day) and top 5 quizzes/creators/colleges.
- **College admin:** members by role/department, quizzes by status, attempts + pass rate by department, top/bottom quizzes, pending evaluations, learning items, recent activity.
- **Teacher:** own departments only — assigned quizzes, attempts, pending evaluations, average by quiz, students at risk (below pass on last 3).
- **Creator:** quizzes, attempts, sales, earnings (net, held, paid out), learning views/downloads, top quizzes.
- **Student:** attempts, average %, best grade, certificates, trend of last 10 results, per-category performance.
All aggregate SQL (no N+1, no loading rows into memory); indexes added where EXPLAIN shows seq scans on large tables.

## 2. Reports (`/api/reports/{key}`; JSON cursor page + `/export?format=csv|xlsx|pdf`)
Keys: `results` (per attempt), `results-by-quiz`, `results-by-department`, `results-by-teacher`, `student-history`, `attempts-integrity` (events summary), `payments`, `earnings`, `learning-content`, `users` (admin), `emails` (admin).
Filters (9): from, to, organisationId (admin only), departmentId, teacherId, quizId, categoryId, status, studentId (+ gateway for payments). Scope enforced server-side: admin all; college admin own college; teacher own departments; creator own content; student own data only (student-history, results).
- `export_job` (id, user_id, report_key, filters jsonb, format, status `QUEUED→RUNNING→DONE|FAILED`, `DONE→EXPIRED`, row_count, storage_key, size, created/finished/expires_at, error). Job runner (scheduler, `app.scheduling`), 1–2 concurrent; files via StorageService; cleanup job deletes expired files. `GET /api/exports?cursor`, `GET /api/exports/{id}/download` (owner only).
- Excel: header styling, frozen header row, column widths, dates as real dates. PDF: landscape table, title, filters line, generated-at, page numbers. CSV: UTF-8 BOM, formula-injection guard (reuse Phase 9 CSV helper).

## 3. Admin
- `GET/PUT /api/admin/platform-settings` — single screen over existing settings (sender name/address from email settings, commission default, requireVerifiedEmailToAttempt, reminder offsets, contactFormEnabled, requireReviewForPublic, requireLoginForNoteDownload, learningNoteMaxMb, collegeMediaQuotaMb, homeLearningRowsVisible (new, default true)). Reuse existing stores; no duplication.
- `PUT /api/admin/users/{id}/platform-roles {roles, reason}` with safeguards above.
- Read-only platform views: `GET /api/admin/departments?organisationId&q&cursor`, `GET /api/admin/teachers?...`, `GET /api/admin/students?...` (with college/department columns, links to college detail).

## 4. Gaps
- `POST /api/me/email {newEmail, currentPassword}` → sets pending email, sends verify link to new address and notice to old; address switches only after verification; uniqueness checked; rate limited.
- `DELETE /api/learning/items/{id}/cover` (revision rules as Phase 12 for published public items).
- `homeLearningRowsVisible` setting exposed on public home endpoint.
- Learning covers: new `GET /api/learning/items/{id}/cover` with visibility check; non-public items' covers no longer served through the open media endpoint (public items unchanged).

## 5. Frontend
Dashboards per role (cards + charts: lightweight chart library or SVG; accessible colours; Refresh button with "updated hh:mm"); Reports page (report picker, 9 filters shown per role, results table via CollectionView Table, export menu CSV/Excel/PDF, background job toast); My exports page (status, download, expiry); Admin platform settings screen; user detail role editor with reason + safeguards messages; read-only Departments/Teachers/Students admin pages; profile change-email flow; learning editor remove-cover; home rows honour setting. 375 px + 1366 px; reuse components/ui; Grid/Table where lists.

## 6. Tests
Backend: each dashboard numbers against seeded data; tenant isolation matrix for every dashboard and report (college A never sees B; teacher limited to departments; student own only); filters; cache + refresh; export formats valid (CSV BOM, xlsx opens via POI, PDF magic), background job lifecycle + expiry + owner-only download; role change safeguards; platform settings round trip; change-email flow; cover delete + private cover endpoint; migration test if V18. Frontend: dashboards per role, reports filters + export, exports page, settings, role editor, change email, remove cover.
