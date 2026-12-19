# Phase 10 spec: Email & notifications (frozen 2026-12-19, workload 20261219-0013)

Builds on the Phase 4 email core (`email_outbox`, `EmailService.queue`, scheduler, retry + fallback, DEV/Gmail/SES/SendGrid, admin log). Never remove existing behaviour; every new restriction is an admin setting defaulting to today's behaviour. Dates YYYY-MM-DD. Cursor pagination. RBAC on every API and screen.

## Owner decisions
- Email verification is **soft**: users log in at once; a banner asks them to verify. Admin setting `requireVerifiedEmailToAttempt` (default **false**) blocks starting quizzes until verified (409 `EMAIL_NOT_VERIFIED`).
- Opt-out for **non-critical** emails only: quiz assigned, quiz scheduled, exam reminder, exam cancelled, attempt submitted receipt. Always sent: password reset, verification, invite, result published, certificate issued, security notices.
- Reminders **24 h and 1 h** before the exam window opens; offsets are an admin setting (list of ISO-8601 durations, default `PT24H,PT1H`).
- Result-published and certificate-issued emails **attach the PDF** (result card / certificate) **plus a link**.

## Coverage rows pulled in (REQUIREMENTS_COVERAGE.md)
Reusable templates with dynamic data; welcome/activation; email verification; password reset; exam events (assigned, reminder, scheduled, cancelled, attempt, result); PDF attachments; report cards by email; student exam notification emails; admin-editable templates; contact form enable.

## 1. Data (V15, never edit V1–V14)
- `email_outbox`: attachments support — new table `email_attachment` (id, outbox_id FK, filename, content_type, kind `RESULT_CARD|CERTIFICATE`, ref_id). PDF bytes are **generated at send time** from ref_id (no blobs stored); max 5 MB total per email.
- `auth_token` (id, user_id, purpose `PASSWORD_RESET|EMAIL_VERIFY`, token_hash SHA-256 unique, expires_at, used_at, created_at, requested_ip). Reset valid 60 min, verify 72 h; single use; new token invalidates older unused ones of the same purpose.
- `users.email_verified_at` (null = unverified). Backfill: existing users verified = now() (do not nag existing accounts); imported/invited accounts that set their password via invite link are verified.
- `email_template` (key, subject, html_body, text_body, updated_by, updated_at, version) + `email_template_history`. No row = built-in file template (current behaviour). Template keys: all existing + `password-reset`, `email-verify`, `quiz-scheduled`, `exam-reminder`, `exam-cancelled`, `attempt-submitted`, `contact-received`, `password-changed`.
- `notification_preference` (user_id, category, enabled) — categories `QUIZ_ASSIGNED, QUIZ_SCHEDULED, EXAM_REMINDER, EXAM_CANCELLED, ATTEMPT_RECEIPT`; no row = enabled.
- `exam_reminder_sent` (assignment/quiz id, user_id, offset) unique — idempotent reminders (or reuse outbox dedupe_key `reminder:{quizId}:{userId}:{offset}`).
- `contact_message` (id, name, email, subject, message ≤ 5000, status `NEW→READ→ARCHIVED`, created_at, ip). 
- `platform_setting` rows (or existing settings table): `requireVerifiedEmailToAttempt=false`, `examReminderOffsets=PT24H,PT1H`, `contactFormEnabled=true`.

## 2. API
- `POST /api/auth/forgot-password {usernameOrEmail}` → always 202 same body; rate limit per IP and per account (reuse PublicRateLimiter; 5/15 min); queues `password-reset` only if account active with email.
- `POST /api/auth/reset-password {token, newPassword}` → 200; invalid/expired/used → 400 `TOKEN_INVALID`; password policy as existing change-password; clears mustChangePassword; queues `password-changed`; audit.
- `POST /api/me/email/verify-request` (auth, 3/hour) ; `POST /api/auth/verify-email {token}` (public) → sets email_verified_at; `/api/me` + login expose `emailVerified`.
- Changing own email resets email_verified_at and sends a new verify mail.
- `GET/PUT /api/me/notification-preferences` (list of {category, enabled, label}).
- Admin templates (PLATFORM_ADMIN): `GET /api/admin/email-templates`, `GET/PUT/DELETE(reset) /api/admin/email-templates/{key}`, `POST .../{key}/preview {subject,html,text}` with sample data, `GET .../{key}/history`. Validation: unknown placeholders rejected with field error; HTML escaped values; templates can't inject script.
- Admin settings: `GET/PUT /api/admin/notification-settings` (the three settings).
- Contact: `POST /api/public/contact` (rate limited 5/hour/IP, honeypot field, 404 `CONTACT_DISABLED` when off) → stores + queues `contact-received` to platform admin address(es); `GET /api/admin/contact-messages?cursor&status`, `PATCH .../{id} {status}`.
- Events (queued after commit, deduped): quiz assigned (exists — add preference check), quiz scheduled/rescheduled (window set/changed on published assigned quiz), exam cancelled (assignment removed or quiz unpublished/archived with pending participants), attempt submitted receipt (manual submit and auto-submit; **not** for auto-published results — owner rule "No email" for instant results stays), result published (attach result-card PDF), certificate issued (attach certificate PDF), reminders via scheduler job (`app.scheduling` respected; interval PT5M; only users who haven't started/finished).
- Preference + platform setting checks happen at queue time; skipped sends are logged (outbox status `SKIPPED_PREFERENCE`) not silently dropped.

## 3. Frontend
- `/forgot-password` (link on login page), `/reset-password?token=` (strength hint, success → login).
- `/verify-email?token=`; banner in app shell for unverified users with "Resend" (cooldown); blocked-start message when 409 `EMAIL_NOT_VERIFIED`.
- Profile: Notification settings section (toggles; critical ones shown locked with reason).
- Admin: Email templates list (Grid/Table) → editor with subject/HTML/text, placeholder list, live preview (sandboxed iframe), history, reset to default.
- Admin: Notification settings (verification requirement, reminder offsets, contact form on/off).
- Admin: Contact messages (Grid/Table, status filter, mark read/archive).
- Public Contact page form enabled (hidden when disabled), success state.
- All screens 375 px + 1366 px; reuse components/ui; never await browser permission APIs without timeout.

## 4. Tests
Backend: token hashing/expiry/single-use/invalidation; forgot-password same response for unknown user + rate limit; reset flow end to end; verification + soft/required setting; preferences honoured and critical always sent; template override/preview/placeholder validation/reset/history; each event queues exactly one mail (dedupe) incl. reminders at both offsets and not for started users; auto-published instant results still send no email; attachments generated (PDF magic) at send; contact form rate limit/honeypot/disabled; V15 migration test (backfill verified). Frontend: forgot/reset/verify pages, banner + resend, preferences, template editor preview, contact form, admin contact list.
