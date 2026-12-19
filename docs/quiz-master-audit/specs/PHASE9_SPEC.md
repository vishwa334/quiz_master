# Phase 9 spec (frozen): results, report cards, certificates

Workload 20261219-0012 · Owner-approved 2026-12-19 · Branch `feat/20261219-0012-phase9` · Migration `V14__results_cards.sql` (never edit V1–V13).

Owner decisions: grade scale default A+ ≥90, A ≥80, B ≥70, C ≥60, D ≥50, F below (percentage), editable per organisation (college/creator/platform), quiz can switch grades off; Pass/Fail still from pass marks. Branding: college quizzes show the college logo + name and the student's photo; individual creator and platform quizzes show the Quiz Master logo. Every user can upload a profile photo; college admins upload the college logo. Certificates issued manually by staff (teacher within scope, college admin, creator, platform admin), single or bulk, only for PUBLISHED + passed attempts; revocable with reason. Answer review per quiz: `SCORE_ONLY` | `MY_ANSWERS` | `FULL` (default FULL: answers + correct answers + explanations); evaluator comments always shown.

Covers REQUIREMENTS_COVERAGE rows: M2 report cards / teacher result cards + PDF; M2 student results + result cards + certificates; M5 result card with all fields, preview, PDF, print, verification id; M8 Result card + Certificate; staff results reports per quiz (stats + CSV).

## 1. Data (V14)
- `users.photo_media_id` FK media_asset NULL; `organisation.logo_media_id` FK NULL (reuse MediaService: image types JPG/PNG/WebP, ≤ 2 MB, server-side type sniffing, stored key, no SVG).
- `grade_scale(id, organisation_id UNIQUE NULL → NULL = platform default, bands JSONB [{grade, minPercent}] sorted desc, updated_by, updated_at)`; seed platform default. Validation: 1–12 bands, unique grades ≤ 5 chars, minPercent 0–100 strictly descending, last band min 0.
- `quizzes.show_grades BOOLEAN default true`, `quizzes.review_mode VARCHAR(20) default 'FULL'` (check SCORE_ONLY|MY_ANSWERS|FULL).
- `quiz_attempt.verification_code VARCHAR(16) UNIQUE` (assigned at PUBLISH, random unambiguous base32, e.g. `QM-7K3D-9XPA`), `grade VARCHAR(5) NULL` (frozen at publish from the scale in force), `percentage NUMERIC(5,2)`. Backfill existing PUBLISHED attempts (code + percentage + grade from platform default; grade NULL when max_score 0).
- `certificate(id, attempt_id UNIQUE active, verification_code UNIQUE, issued_by, issued_at, status ISSUED|REVOKED, revoked_by, revoked_at, revoke_reason ≤ 500)`; state machine ISSUED → REVOKED (reissue = new row allowed after revoke).

## 2. API
- `PUT /api/me/photo` (multipart) / `DELETE /api/me/photo`; `PUT /api/org/logo` (COLLEGE_ADMIN, own org) / `DELETE`. Photo/logo served through existing media URL pattern; profile/me views include `photoUrl`, org views `logoUrl`.
- Grade scale: `GET/PUT /api/org/grade-scale` (college admin, creator for own org, admin for platform), `GET /api/admin/grade-scale/default`, `PUT` (ADMIN). Quiz request/view: `showGrades`, `reviewMode`.
- Result card: `GET /api/attempts/{id}/result-card` (student own, PUBLISHED only; staff in scope any status ≥ EVALUATED) → JSON with: owner branding (type, name, logoUrl or null → frontend uses Quiz Master logo), student (name, username, registration/roll no if membership has one, department(s), organisation, photoUrl), exam (quiz title, subject/category path, attempt no, startedAt, submittedAt, time taken), score (max, obtained, percentage, grade if showGrades, passed, passMarks, correct, incorrect, unattempted, marks by question type), evaluatedBy name, publishedAt, verificationCode, verifyUrl.
- PDF: `GET /api/attempts/{id}/result-card.pdf` (same access) — OpenPDF, A4 portrait, logo + photo images embedded (fallback initials box), QR (ZXing) of verifyUrl, footer "Powered by Quiz Master". `GET /api/certificates/{id}.pdf` (student own ISSUED, staff in scope) — A4 landscape.
- Review: `GET /api/attempts/{id}/review` (student own, PUBLISHED only) per review_mode: SCORE_ONLY → 403-style 409 `REVIEW_NOT_AVAILABLE`; MY_ANSWERS → question text, own answer, marks awarded, comment; FULL → plus correct options/accepted answers/explanation. From the attempt snapshot only.
- Certificates: `POST /api/org/attempts/{id}/certificate`, `POST /api/org/quizzes/{id}/certificates` {attemptIds ≤ 500} (skip ineligible, return counts), `POST /api/org/certificates/{id}/revoke` {reason}; `GET /api/me/certificates?cursor`; email `certificate-issued` (dedupe `cert:{id}`), audit issue/revoke.
- Verify (public, permitAll, rate-limited like other public endpoints): `GET /api/public/verify/{code}` → {kind RESULT|CERTIFICATE, status VALID|REVOKED, studentName, quizTitle, ownerName, result (Pass/Fail + grade/percentage), date}; unknown → 404 identical shape. No username, email, photo or answers.
- Staff stats: `GET /api/org/quizzes/{id}/results/summary` (published+evaluated: count, average, highest, lowest, pass rate, grade distribution, average time) within teacher scope; `GET /api/org/quizzes/{id}/results.csv` (streamed, scope-filtered, CSV-injection safe: prefix ' for = + - @); `GET /api/org/students/{userId}/results?cursor` (staff in scope).
- Student list `GET /api/me/attempts` items gain `percentage`, `grade`, `verificationCode`, `certificateId`.

## 3. Frontend (9c)
- My account: profile photo upload (preview, square crop/center, remove); college settings: logo upload. Reuse an image-upload component (extend existing creator avatar uploader, no duplicate). Header avatar shows the photo everywhere.
- Result card page `/results/:attemptId` (student & staff) with print stylesheet (A4), "Download PDF", QR and verification code; same component used in staff attempt page ("Result card" action).
- Review page `/results/:attemptId/review` per mode; My results (Grid/Table) actions: View result card, Download PDF, Review answers, Certificate (if issued). `My certificates` page (Grid/Table).
- Staff: Attempts tab summary strip (avg/high/low/pass rate/grades bar) + "Export CSV"; ActionMenu "Issue certificate" / "Revoke certificate" (reason via modal) + bulk "Issue certificates" for selected passed; quiz Settings: "Show grades", "Answer review after results" select; org settings "Grade scale" editor (table of bands, validation, reset to default).
- Public `/verify/:code` page (no login) + `/verify` form to type a code.
- Real browser check ≥1280 px and 375 px; print preview check.

## 4. Tests
Backend: grade calc + scale validation + per-org override + quiz off; percentage/grade frozen at publish; backfill; card access matrix (student own only after publish, staff scope, other org 404); review modes and no leakage before publish; PDF endpoints return application/pdf with %PDF header and include verification code text; certificate eligibility, bulk counts, revoke, email once, audit; verify valid/revoked/unknown identical 404, no private fields; CSV scope + injection escaping; photo/logo upload validation (type sniff, size, SVG refused) and isolation. Frontend RTL: upload preview/remove, result card renders all fields + no grade when off, review modes, certificate actions + revoke reason, grade scale editor validation, verify page states, CSV button.
