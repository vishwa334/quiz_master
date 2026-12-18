# Phase 4 spec (frozen): bulk teacher/student management + email queue

Workload 20261218-0007 · Owner-approved 2026-12-18 · Branch `feat/20261218-0007-phase4` · Migrations `V4__email_outbox.sql` (piece 4b-2, built first) and `V5__member_import.sql` (piece 4b) (never edit V1–V3).

Owner decisions: one-time credentials download; preview then import valid rows; max 1,000 rows; email always via queue + scheduler; providers Gmail (SMTP + app password), Cloudflare, AWS SES, SendGrid, plus DEV mailbox (default); retry with backoff then fall back to a backup provider; dev mailbox only until the owner adds credentials.

Conventions as Phase 3 (PHASE3_SPEC §6–7): ApiError shape, CursorPage, TenantContext (org from context only, other-org ids → 404), AuditService in same transaction, @PreAuthorize on every endpoint, constructor injection, dates YYYY-MM-DD in UI, no secrets in DB/logs.

## 1. Bulk import (piece 4b)

### 1.1 CSV format
UTF-8 (BOM allowed), comma separated, header row required, max 1,000 data rows, max 1 MB. Columns (header names case-insensitive, order free):
`role` (TEACHER|STUDENT, required) · `first_name` (required, ≤100) · `last_name` (≤100) · `email` (required, valid, ≤255) · `username` (optional, 3–100, `[A-Za-z0-9._@-]+`; generated from email local part + suffix when blank) · `departments` (required; department names of this college separated by `;`; STUDENT exactly one, TEACHER ≥1; must be ACTIVE) · `registration_no` (required for STUDENT, ≤50, unique per college case-insensitive) · `phone` (≤20).
Cells beginning with `= + - @` or tab/CR are rejected (CSV injection) in every file we export; on import they are just validated as text.
Template: `GET /api/org/imports/template` returns the header + 2 example rows.

### 1.2 Row outcomes
Per row: `VALID` → will create a new user + PENDING-free ACTIVE membership; `EXISTING_USER` → email already belongs to a user: only a membership is added (no password, user keeps theirs) unless they already have that role in this college → `ERROR`; `ERROR` with field messages (bad email, duplicate email or registration number inside the file or in the college, unknown/archived department, department count rule, platform admin account, too long).

### 1.3 Import job state machine (`member_import`)
`PREVIEWED` → `IMPORTED` | `CANCELLED` | `EXPIRED` (24 h after upload, by scheduler). Only the college admin who created it, or any college admin of that college, may act; platform admin read-only.
- `POST /api/org/imports` (multipart `file`) → parses + validates, stores the rows (`member_import_row`, JSON payload + outcome + errors), returns summary `{id, status, totalRows, validRows, existingUserRows, errorRows, createdAt, expiresAt}`. Nothing is created yet.
- `GET /api/org/imports/{id}/rows?outcome&cursor&limit` → cursor page of rows with errors.
- `GET /api/org/imports/{id}/errors.csv` → original columns + `errors` column.
- `POST /api/org/imports/{id}/commit` → creates users/memberships for VALID + EXISTING_USER rows in one transaction (rows re-validated; a row that became invalid is marked ERROR and skipped), status IMPORTED, audit `MEMBERS_IMPORTED` with counts, queues an invitation email per created/added member (§2, template `member-invite`, no password in the email). Returns summary + `credentialsAvailable`.
- `POST /api/org/imports/{id}/cancel`.
- `GET /api/org/imports?cursor&limit` → history.
- `GET /api/org/imports/{id}/credentials.csv` → `username,email,temporary_password` for newly created users. **One time only:** temp passwords are stored AES-GCM encrypted (key from env `CREDENTIALS_KEY`, 32 bytes base64; app refuses to start without it outside tests) and deleted in the same transaction as the download; second call → 410 `CREDENTIALS_ALREADY_DOWNLOADED`; after 24 h scheduler deletes them → 410 `CREDENTIALS_EXPIRED`. Response headers `Cache-Control: no-store`. Audit `IMPORT_CREDENTIALS_DOWNLOADED`. New users have `mustChangePassword=true`.

### 1.4 Bulk member actions
`POST /api/org/members/bulk` `{action: APPROVE|REJECT|SUSPEND|REACTIVATE, membershipIds: [≤200], reason?}` → per-id result `{membershipId, ok, errorCode?}`; each id goes through the existing state machine and guard rails (last admin, self); one audit row per changed membership.

## 2. Email queue, scheduler and providers (piece 4b-2)

### 2.1 Outbox (`email_outbox`)
Columns: id, organisation_id (nullable), template, to_address, to_name, subject, body_text, body_html, status, attempts, next_attempt_at, last_error (≤500, no secrets), provider_used, provider_message_id, created_at, sent_at, created_by, dedupe_key (unique nullable). Index (status, next_attempt_at). Table `email_attempt` (outbox_id, attempt_no, provider, started_at, finished_at, outcome SUCCESS|RETRYABLE|PERMANENT, error).
`EmailService.queue(EmailRequest)` only inserts (joins the caller's transaction; if the business action rolls back no email exists). Nothing in the app sends directly.

### 2.2 State machine
`QUEUED → SENDING → SENT` · `SENDING → RETRYING → SENDING` · `SENDING|RETRYING → FAILED` (5 attempts or permanent error) · `QUEUED|RETRYING|FAILED → CANCELLED` (admin) · `FAILED → QUEUED` (admin Retry, attempts reset).

### 2.3 Scheduler
`@EnableScheduling`; `EmailDispatchJob` every `app.mail.poll-interval` (default 30 s): claims up to `app.mail.batch-size` (default 50) due rows with `SELECT … FOR UPDATE SKIP LOCKED` → SENDING (commit) → sends outside the DB transaction → records result. Rows stuck in SENDING > 10 min return to RETRYING (crash recovery). Backoff after attempt n: 1 m, 5 m, 30 m, 2 h, 12 h. Attempt 1–2 use primary provider, attempts 3–5 use `MAIL_BACKUP_PROVIDER` if set. Permanent errors (invalid recipient, 4xx except 408/429) → FAILED immediately. Daily cap per provider `app.mail.daily-limit.<provider>` (Gmail default 450); over the cap → try backup or defer to next day. Also scheduled: expire imports/credentials (hourly). Scheduling can be disabled with `app.scheduling.enabled=false` (tests).

### 2.4 Providers (one `EmailProvider` interface: `name()`, `send(OutgoingEmail) → SendResult{ok, retryable, messageId, error}`)
Selected by env `MAIL_PROVIDER` (DEV|GMAIL|SES|SENDGRID|CLOUDFLARE, default DEV) and `MAIL_BACKUP_PROVIDER` (optional). Sender `MAIL_FROM`, `MAIL_FROM_NAME`. A provider bean is created only when its settings exist; startup fails clearly if the selected provider is not configured.
- **DEV**: stores the rendered email in `dev_mailbox` (never sends); admin viewer.
- **GMAIL**: Spring `JavaMailSender`, `smtp.gmail.com:587` STARTTLS, `GMAIL_USERNAME`, `GMAIL_APP_PASSWORD`; auth failure → permanent; connection/timeouts → retryable.
- **SES**: AWS SDK v2 `SesV2Client.sendEmail`, `AWS_REGION`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` (default credential chain allowed); throttling/5xx → retryable; MessageRejected/MailFromDomainNotVerified → permanent.
- **SENDGRID**: HTTPS `POST https://api.sendgrid.com/v3/mail/send`, `Authorization: Bearer SENDGRID_API_KEY` via Spring `RestClient` (no SendGrid SDK needed); 202 ok; 429/5xx retryable; other 4xx permanent.
- **CLOUDFLARE**: see §2.6 (from research).
Timeouts 10 s connect / 30 s read for all HTTP/SMTP providers. Logs never include keys, passwords, or email bodies.

### 2.5 Templates
`templates/email/<name>.txt` + `.html` (Thymeleaf or simple `{{var}}` replacement with HTML escaping of all variables). Initial templates: `member-invite` (college name, login link, username — never a password), `import-finished` (to the college admin: counts), `test-email`. Branding: Quiz Master name, indigo header, plain-text alternative always included.

### 2.6 Cloudflare
**Deferred by owner 2026-12-18 to Phase 11; not built in Phase 4.** Only the CLOUDFLARE enum value + provider extension point exist; selecting it fails startup with "Cloudflare provider not available yet". Research notes kept for later:

Cloudflare Email Service – Email Sending (Beta, researched 2026-12-18 from developers.cloudflare.com/email-service). REST, no Worker needed, no Java SDK → Spring RestClient.
- `POST https://api.cloudflare.com/client/v4/accounts/{CLOUDFLARE_ACCOUNT_ID}/email/sending/send`, headers `Authorization: Bearer CLOUDFLARE_API_TOKEN` (permission "Email Sending: Edit"), JSON `{to, from, subject, html, text}`.
- Success: `{"success":true,"result":{"message_id","delivered":[],"permanent_bounces":[],"queued":[],"suppressed_recipients":[]}}`; treat recipient in permanent_bounces or suppressed_recipients as PERMANENT failure even on HTTP 200; message id = result.message_id.
- Retryable: 429 (daily cap → prefer backup provider), 5xx, timeouts. Permanent: 400, 401, 403, 404.
- Limits: 50 recipients/email, 25 MiB; sender domain must be onboarded in Cloudflare (DNS on Cloudflare); Workers Free plan delivers only to verified addresses. Daily quota unpublished → `app.mail.daily-limit.cloudflare` default 100.
- Env: CLOUDFLARE_ACCOUNT_ID, CLOUDFLARE_API_TOKEN. Beta product: owner to confirm pricing before production.

### 2.7 Admin APIs (platform ADMIN)
`GET /api/admin/emails?status&provider&q&cursor&limit`, `GET /api/admin/emails/{id}` (with attempts), `POST /api/admin/emails/{id}/retry`, `POST /api/admin/emails/{id}/cancel`, `POST /api/admin/emails/test {to}` (queues `test-email`), `GET /api/admin/emails/config` (active + backup provider names, sender, daily counts — never secrets), `GET /api/admin/dev-mailbox?cursor&limit`, `GET /api/admin/dev-mailbox/{id}`. College admins: `GET /api/org/emails?cursor&limit` (own organisation's emails, recipient + status only).
Audit: `EMAIL_RETRIED`, `EMAIL_CANCELLED`, `EMAIL_TEST_QUEUED`.

## 3. Frontend (piece 4c)
Reuse Phase 3 components. College admin: Members → "Import from CSV" wizard: 1 Download template · 2 Upload (client pre-check size/rows) · 3 Preview (summary StatCards, rows table filterable by outcome, download errors CSV) · 4 Import (confirm) · 5 Credentials: big warning "download now — available once, expires in 24 h", Download button, after download shows "downloaded". Import history page. Members: checkbox selection + bulk Approve/Reject/Suspend/Reactivate with confirm + per-row result toast. College "Emails" page (sent invites status). Platform admin: Email log (filters, detail drawer with attempts, Retry/Cancel), Email settings (read-only active/backup provider, sender, today's counts, "Send test email"), Dev mailbox viewer (rendered HTML in a sandboxed iframe `sandbox=""` + text tab).

## 4. Tests (must all pass with the existing 83 backend + 37 frontend)
Backend unit: CSV parser (BOM, quoting, header aliases, 1,001 rows rejected, injection cells), row validation matrix, username generation, AES-GCM round trip, backoff schedule, provider error classification (simulated HTTP via MockRestServiceServer / mocked SES client / GreenMail or mocked JavaMailSender), template escaping. Integration (it_test, real JWTs): preview → commit creates members; credentials download once then 410; other college's import id → 404; teacher/student → 403; bulk approve with mixed results; queued email exists after commit and none after a rolled-back action; dispatch job sends via DEV, retries with a failing fake provider, falls back to backup, marks FAILED after 5; SKIP LOCKED claim (two workers never send the same row); admin retry/cancel; config endpoint shows no secrets. Frontend RTL: wizard steps, credentials warning + single download, bulk selection, email log retry.

## 5. Demo landing content and illustrations (piece 4e, owner-approved 2026-12-18)
- **Illustrations:** original, hand-built SVG illustrations bundled in the frontend (`src/assets/illustrations/`, served as static files, not via the media upload API): hero (students with laptops/exam), audiences (college, teacher, student, creator), how-it-works steps, features, about, become-a-creator, college-registration. Theme colours (indigo/teal), decorative `alt=""` or meaningful alt text. Rendering rule: section `image` set → uploaded media; empty → bundled default illustration. Admin removing an image restores the default. No stock/copied images.
- **Content:** migration `V6__demo_site_content.sql` updates `draft_json` + `published_json` (+ history row, version+1) **only for sections still at published_version 1 whose draft equals published** (never edited by an admin). Richer, honest educational copy: hero, audiences (4), how it works (3), features (6, unbuilt ones marked "coming soon"), new `subjects` section (Mathematics, Physics, Computer Science, English, General Knowledge, Aptitude) and `faq` section (6 Q&A) on home, richer About. No fake testimonials, numbers or prices. New sections/fields must be added to `SiteContentSchema` and the frontend schema mirror; frontend defaults (`siteDefaults.json`) regenerated to match.
- Tests: migration leaves an admin-edited section untouched (it_test), schema accepts new sections, frontend renders default illustration when image empty and uploaded image when set.

## 6. Member edit and remove (piece 4f, owner-approved 2026-12-18)
Gap found against roadmap Phase 4 ("college admin CRUD of teachers/students").
- `PUT /api/org/members/{membershipId}` (COLLEGE_ADMIN) `{firstName, lastName, email, phone, registrationNo}`: validation as create; email unique across users (409 `EMAIL_TAKEN`); registrationNo unique per college case-insensitive (409), required for students; changes to user fields apply to the person's account everywhere (only allowed when the user has no memberships in OTHER organisations and is not a platform admin; otherwise only registrationNo is editable and the response says which fields are locked: `lockedFields`). Audit `MEMBER_UPDATED` with changed field names only (no values).
- `POST /api/org/members/{membershipId}/remove {reason?}`: new terminal MembershipStatus `REMOVED` reachable from PENDING, ACTIVE, SUSPENDED; guards: last college admin, self → 409. Quiz results/history kept; user account kept. Removed members hidden from Members list by default (status filter shows them). Re-adding the same person with the same role creates the membership again as ACTIVE (reuse the row: REMOVED → ACTIVE via add-member only). Audit `MEMBER_REMOVED`. Bulk action `REMOVE` added to `/members/bulk`.
- Frontend: "Edit details" in the row Actions menu → modal with locked-field notice; "Remove from college" with ConfirmModal explaining history is kept; bulk bar gets Remove.
- Tests: edit happy path, duplicate email/reg no 409, locked fields for multi-org user, remove guards, removed hidden by default, re-add reactivates, bulk remove, audit rows; RTL for modal + remove confirm.
