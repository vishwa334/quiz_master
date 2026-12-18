# Phase 5 spec (frozen): individual creators

Workload 20261218-0008 · Owner-approved 2026-12-18 · Branch `feat/20261218-0008-phase5` · Migration `V7__creators.sql` (never edit V1–V6).

Owner decisions: creators active instantly (platform admin can suspend); profile fields photo, bio, subjects, social links, qualifications all optional (display name required); public link chosen by the creator, unique, changeable once per 30 days with redirect from old links; one login may hold creator + college roles; keep everything local (no push).

Conventions: PHASE3_SPEC §6–7, Phase 4 code (TenantContext, AuditService, CursorPaging, ApiError, StorageService/MediaService magic-byte image checks, EmailService.queue). Already present: `OrganisationType.INDIVIDUAL`, `MembershipRole.CREATOR` (no departments), `organisation.slug` UNIQUE.

## 1. Data (V7)
- A creator = one `organisation` of type INDIVIDUAL, status ACTIVE on creation, with exactly one ACTIVE membership role CREATOR (the owner). A user may own at most one creator workspace (409 `ALREADY_CREATOR`).
- `creator_profile(organisation_id PK/FK, display_name VARCHAR(100) NOT NULL, bio VARCHAR(1000), photo_key VARCHAR(200) FK media_asset.storage_key NULL, qualifications VARCHAR(500), subjects TEXT (JSON array of ≤10 tags, each ≤40 chars), website_url, youtube_url, linkedin_url (VARCHAR(255), https only, host must match for youtube.com/youtu.be and linkedin.com), slug_changed_at TIMESTAMPTZ, created_at, updated_at)`.
- `creator_slug_history(old_slug VARCHAR(40) PK, organisation_id FK, changed_at)` for redirects; an old slug can never be reused by another creator.
- Media: creators may upload their own photo; `media_asset` gains nullable `organisation_id` (owner); creators list/see only their own media; platform admin media stays as is.

## 2. Slug rules
3–40 chars, lowercase `a-z0-9-`, no leading/trailing/double hyphen; reserved: admin, api, login, register, logout, creator, creators, college, colleges, quiz, quizzes, explore, about, pricing, contact, terms, privacy, refund-policy, become-a-creator, college-registration, profile, student, teacher, settings, help, support, static, media, www, quizmaster. Unique across organisation slugs AND creator_slug_history. Suggestion endpoint returns a free slug derived from the display name (append -2, -3…). Change allowed when slug_changed_at is null or ≥30 days ago, else 409 `SLUG_CHANGE_TOO_SOON` with `nextChangeAt`. Changing records the old slug in history.

## 3. State machine
Creator organisation uses existing OrganisationStatus: ACTIVE ⇄ SUSPENDED (platform admin only, reason optional, audit `CREATOR_SUSPENDED` / `CREATOR_REACTIVATED`). Suspended creator: CREATOR authority not granted (TenantContext already ignores non-ACTIVE orgs), public profile → 404 with code `CREATOR_UNAVAILABLE`.

## 4. APIs
- `GET /api/creators/slug-suggestion?name=` (authenticated) → `{slug, available}`; `GET /api/creators/slug-available?slug=` → `{available, reason?}`.
- `POST /api/me/creator` (authenticated, any user incl. college members; not platform ADMIN → 409) `{displayName, slug}` → creates org + membership + profile, returns `{organisationId, slug, jwtToken}` (token already switched to the new organisation). Audit `CREATOR_CREATED`. Queues email template `creator-welcome` (recipientName, publicLink).
- Creator (ORG_CREATOR in active org): `GET /api/creator/profile`, `PUT /api/creator/profile` (all optional fields except displayName; validation 400 with fields), `PUT /api/creator/slug {slug}`, `POST /api/creator/media` (same image rules as admin media), `GET /api/creator/media?cursor&limit`.
- Public (no auth): `GET /api/public/creators/{slug}` → `{slug, displayName, bio, photoUrl, qualifications, subjects, links:{website,youtube,linkedin}, memberSince (YYYY-MM-DD)}`; an old slug → 200 with `{redirectTo: newSlug}` (frontend redirects, replace history); unknown → 404. Never exposes email, user id or organisation id.
- Platform admin: `GET /api/admin/creators?status&q&cursor&limit` (displayName, slug, owner username/email, status, createdAt), `POST /api/admin/creators/{id}/suspend {reason?}`, `POST /api/admin/creators/{id}/reactivate`.
- Login/switch: memberships list includes the creator workspace (type INDIVIDUAL) so the avatar menu switcher works with existing `POST /api/auth/switch-organisation`.

## 5. Frontend
- Public "Become a creator" page CTA → logged out: register then continue; logged in: modal/page "Create your creator profile" (display name, slug with live availability + suggestion, preview of link) → success → creator dashboard.
- Creator area (AppShell nav for CREATOR): Dashboard (profile completeness checklist, public link with copy, "Quizzes coming soon"), Profile editor (photo upload/remove via own media, bio with counter, qualifications, subjects tag input ≤10, social links with https hint), Public link settings (change slug, shows next allowed change date YYYY-MM-DD).
- Public profile page `/creator/:slug` (SEO title/description via usePageMeta, default illustration when no photo, links open with rel="noopener noreferrer nofollow", handles redirectTo and CREATOR_UNAVAILABLE).
- Avatar menu: role badge "Creator", switcher lists creator workspace alongside colleges; dashboard target `/creator/dashboard`.
- Platform admin: Creators list (filters, suspend with reason, reactivate, link to public page).

## 6. Payout placeholder
Creator dashboard card "Payouts — set up in a later release"; no bank/KYC fields stored anywhere.

## 7. Tests
Backend unit: slug validation/reserved/suggestion, link validation (https, host rules), subjects limits, 30-day rule. Integration (it_test, real JWTs): become creator → token has org → profile edit → public page (no private fields) → slug change → old slug redirect → second change within 30 days 409 → another user cannot take old slug → college teacher can also become creator and switch → platform admin cannot → suspend → public 404 + creator endpoints 403 → reactivate; creator media isolation (creator B cannot list A's media); audit rows; welcome email queued. Frontend RTL: create flow with availability check, profile editor validation, public page redirect + unavailable, avatar switcher shows creator workspace, admin suspend.

## 8. Mandatory runtime check (lesson from Phase 4)
Before reporting done, the build agent must start the real app once with the normal `.env` (scheduling ON) against a COPY schema or with Flyway pointing at `it_test`, confirm "Started QuizMasterBackendApplication", then stop it.

## 9. Collection view redesign: grid + table everywhere (piece 5e, owner request 2026-12-18)
Standing rule from now on: **every page that shows a collection offers Grid and Table views** through one shared component, and no page keeps the old card design (green Start button, boxed "3 Minutes / 3 Questions / Marks : 15" chips).
- New shared `CollectionView` (components/ui): props `items`, `columns` (table), `renderCard` (grid), `getKey`, `loading`, `empty`, `onLoadMore/hasMore` (cursor), `storageKey`; segmented toggle "Grid | Table" (aria-pressed, keyboard), remembered per page in localStorage; responsive (grid 1/2/3/4 columns; table scrolls horizontally on small screens with the first column sticky). Reuses DataTable/DataGrid, EmptyState, LoadingBlock, ActionMenu.
- New shared `QuizCard`: title, category badge, description (2-line clamp), meta row with icons and correct plurals ("1 minute", "3 minutes", "1 question", "5 marks"), primary "Start quiz" button in theme indigo, card hover state; same component for admin quiz lists (with ActionMenu instead of Start).
- Apply to every collection page: student quizzes (/quizzes, explore logged-in), student results (/quizResults), admin categories, quizzes, questions, all results, colleges, applications, users, creators, audit logs, imports, emails (admin + college), dev mailbox, media library, college members, departments, teacher students, creator media. Behaviour, filters and API calls unchanged.
- Tests: CollectionView toggle + persistence + keyboard; QuizCard plurals; one page per area renders both views.
