# Phase 3 addendum: frontend redesign, public site, avatar menu

Workload 20261218-0005 · Approved by owner 2026-12-18 (after the backend spec freeze; backend unaffected). Pulls the public website (roadmap Phase 7, Module 9 pages) forward.

## Owner decisions
| Topic | Decision |
|---|---|
| Look | "Clean education": light background, deep indigo primary, teal accent, rounded cards, generous white space |
| Fonts | Quicksand (headings, UI), "Artifakt Element" with system sans-serif fallback (body); self-hosted/Google Fonts for Quicksand only |
| Landing / public site | Full public site now: Home, Explore Quizzes, About, Pricing, Contact, Terms, Privacy, Refund Policy, Become a Creator, College Registration (uses `POST /api/public/college-applications`), Login, Register |
| Avatar menu | All: avatar with initials, name, current role badge, dashboard link, college switcher (when >1 membership), profile, change password, logout |

## Design system (one place: `src/theme/`)
- Tokens as CSS variables: `--qm-primary #3730A3` (indigo-800), `--qm-primary-600 #4F46E5`, `--qm-accent #0D9488` (teal-600), `--qm-bg #F8FAFC`, `--qm-surface #FFFFFF`, `--qm-text #0F172A`, `--qm-muted #64748B`, `--qm-danger #DC2626`, `--qm-success #16A34A`, radius 12px, shadow-sm/md, spacing scale 4/8/12/16/24/32/48.
- Contrast: all text/background pairs WCAG AA.
- Tailwind (already installed) configured with these tokens; keep react-bootstrap working for existing pages but restyle via tokens. No new UI library.
- Reusable components (`src/components/ui/`): `Button`, `Card`, `Badge`, `Avatar`, `AvatarMenu`, `PageHeader`, `DataTable` (cursor "Load more"), `EmptyState`, `FormField`, `Modal/Confirm`, `StatCard`, `PublicNavbar`, `PublicFooter`, `AppShell` (sidebar + topbar for logged-in areas, role-aware menu).
- Responsive: mobile-first; sidebar collapses to drawer < 768px; public pages fully responsive.
- SEO basics for public pages: per-page `<title>` + meta description (react-helmet-async or document.title), semantic headings. (Server-side pre-render stays a Phase 7 decision.)
- Dates always YYYY-MM-DD.

## Public pages content
- **Home:** hero (headline, sub-text, CTAs "Register your college", "Become a creator", "Explore quizzes"), audience cards (Colleges, Teachers, Students, Creators), how it works (3 steps), features grid (secure exams, instant results, analytics, LMS: marked "coming soon" where not built), latest quizzes (from existing `GET /api/quiz/` only if the visitor is logged in; otherwise a sign-up teaser: no new public quiz API in Phase 3), testimonials placeholder removed (no fake reviews), CTA band, footer.
- **Explore Quizzes:** logged-out: explanation + login/register CTA; logged-in: existing quiz list restyled with category filter.
- **Pricing:** plans shown as "Free during early access" with "Contact us" for colleges; no prices invented.
- **Terms / Privacy / Refund:** clearly marked draft templates "to be reviewed by a lawyer"; no claims of compliance.
- **Contact:** contact details placeholder from config; form disabled with "email support coming soon" (no fake submission).
- **College Registration:** full form → application API → success screen "Application received, status APPLIED".
- **Become a Creator:** explains creators (Phase 5) + register CTA.

## Admin-editable public site content (owner request 2026-12-18)

Decisions: every section's content editable (text, images, button labels/links, show/hide); layout fixed (no page builder); draft → preview → publish with rollback.

### Backend (piece 3b-2, after 3b review) — migration `V3__site_content.sql`
- `site_content(id BIGSERIAL PK, page VARCHAR(40), section VARCHAR(40), draft_json TEXT NOT NULL, published_json TEXT, published_version INT NOT NULL DEFAULT 0, updated_at TIMESTAMPTZ, updated_by BIGINT FK users, published_at TIMESTAMPTZ, published_by BIGINT FK users, UNIQUE(page, section))`
- `site_content_history(id BIGSERIAL PK, site_content_id FK, version INT, content_json TEXT, published_at, published_by, UNIQUE(site_content_id, version))`: every publish is kept; rollback = copy a version into draft then publish.
- `media_asset(id BIGSERIAL PK, storage_key VARCHAR(200) UNIQUE, original_name VARCHAR(255), content_type VARCHAR(50), size_bytes BIGINT, width INT, height INT, uploaded_by FK users, uploaded_at)`
- Section content is JSON validated against a per-section schema (allowed keys, max lengths; links must be relative paths or https URLs; text is plain text, rendered escaped; no HTML).
- Seed (V3) the default content for every section so the site works before any edit.
- `StorageService` interface with `LocalDiskStorageService` (dev, folder from `MEDIA_DIR` env, default `./media`, gitignored); S3 implementation deferred to Phase 15. Uploads: PNG/JPEG/WebP only, checked by magic bytes, max 2 MB, random storage key, served via `GET /api/public/media/{key}` with correct content-type and cache headers; SVG rejected (XSS).
- APIs: `GET /api/public/site-content/{page}` (published only, cacheable) · ADMIN: `GET /api/admin/site-content/{page}` (draft + published + version), `PUT /api/admin/site-content/{page}/{section}` (save draft), `POST .../{section}/publish`, `GET .../{section}/history`, `POST .../{section}/restore/{version}` (into draft), `POST /api/admin/media` (multipart), `GET /api/admin/media?cursor&limit`. Audit actions `SITE_CONTENT_SAVED`, `SITE_CONTENT_PUBLISHED`, `SITE_CONTENT_RESTORED`, `MEDIA_UPLOADED`.
- Tests: schema validation rejects unknown keys / bad links / oversize text; non-image and SVG uploads rejected; public endpoint never returns drafts; publish creates history; restore works; non-admin → 403.

### Frontend
- Public pages read their sections from `GET /api/public/site-content/{page}` (fallback to built-in defaults if the API fails).
- Admin "Website content" screen: pick page → list of sections → form per section (text fields, image picker from media library with upload, button label + link, show/hide toggle), Save draft, Preview (renders the real page component with draft content), Publish, History with Restore.

## Logged-in areas
Avatar menu in the top bar on every logged-in page; role-aware sidebar; existing admin/student pages moved into `AppShell` and restyled without changing their behaviour; new Phase 3 screens per PHASE3_SPEC §9.
