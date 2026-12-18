# Phase 7 spec (frozen): public quiz landing pages

Workload 20261218-0010 · Owner-approved 2026-12-18 · Branch `feat/20261218-0010-phase7` · Migration `V12__public_quiz.sql` (never edit V1–V11).

Owner decisions: free public quizzes need a quick sign-up/login before starting; URL `/quiz/{quiz-slug}` (slug unique platform-wide for PUBLIC quizzes; overrides the roadmap's `/quiz/{creator}/{quiz}`); server-rendered meta tags + sitemap (React stays); home Featured = admin-pinned, Popular = most attempts last 30 days, Latest = newest published.

Covers REQUIREMENTS_COVERAGE.md Phase 7 rows: M1 #11 (public side), M3 public landing page (all listed fields), share link, discover/attempt rules, paid shows price (payment in 11), SEO + responsive; M9 Explore, Public quiz details, home featured/popular/latest quizzes; principle 8 (public access rules for quizzes).

## 1. Data (V12)
- `quizzes.public_slug` VARCHAR(80) NULL, UNIQUE (partial: where not null). Set when a quiz is PUBLIC and PUBLISHED (generated from slug; collision → `-2`, `-3`…); kept when unpublished so links stay reserved; owner can change it (builder), max once per 30 days like creator slugs.
- `quiz_slug_history(old_slug UNIQUE, quiz_id, changed_at)`; old slug → 301 redirect to current. A slug in history can't be taken by another quiz.
- `quizzes.featured_rank` INT NULL (admin pin order; only PUBLIC+PUBLISHED may be pinned; unpinned automatically on unpublish/archive or owner suspension).
- Index for popular: `quiz_results (quiz_quiz_id, attempt_at)` — if `attempt_datetime` is still VARCHAR, add a proper `attempted_at TIMESTAMPTZ` column backfilled from it (parse ISO; unparsable → NULL) and written on every new submit.

## 2. Public read APIs (no auth; never expose answers/correct flags; only PUBLIC + PUBLISHED quizzes of ACTIVE owners — anything else → 404 identical to a missing slug)
- `GET /api/public/quizzes/{slug}` → title, description, instructions, owner {type, name, slug (creator page link if creator), avatar}, category, difficulty, questionCount, durationMinutes, totalMarks, passMarks, pricePaise/currency/free flag, maxAttempts, window (startsAt/endsAt, state UPCOMING/OPEN/CLOSED), publishedAt, shareUrl. Old slug → 200 with `redirectTo` (frontend replaces URL) and server meta route returns 301.
- `GET /api/public/quizzes?q&categoryId&difficulty&free&ownerSlug&sort=latest|popular&cursor&limit` (cursor paging; max 50).
- `GET /api/public/home/quizzes` → {featured[], popular[], latest[]} (≤8 each, cached 60 s in memory, cache evicted on publish/unpublish/feature change).
- Creator page: `GET /api/public/creators/{slug}` gains nothing; creator quizzes via list `ownerSlug`.
- Logged-in extra: `GET /api/me/quizzes/{slug}/status` → attemptsUsed, canStart, blockedReason (WINDOW/ATTEMPTS/PAYMENT_REQUIRED/REQUIRES_EXAM_ENGINE).
- Admin: `GET /api/admin/featured-quizzes`, `PUT /api/admin/featured-quizzes` (ordered quiz ids, max 12, only eligible), audited.

## 3. Taking a public quiz
Any logged-in user may take a free PUBLIC+PUBLISHED quiz (no assignment needed) — extend the 6c access policy; window, max attempts and REQUIRES_EXAM_ENGINE apply; paid (price > 0) → 409 PAYMENT_REQUIRED until Phase 11. Start flow: landing page → if logged out, quick sign-up/login (existing register + login; plain user, no college) with `returnTo=/quiz/{slug}` → back on the landing page → Start → existing instructions page → quiz window. `/quizManual` and quiz window accept the quiz by id as today.

## 4. SEO (server-rendered meta)
Backend serves HTML for crawlers and link previews at `/quiz/{slug}`, `/creator/{slug}` and `/explore` in production: the built React `index.html` with `<title>`, meta description, canonical, Open Graph + Twitter tags (title, description, image = quiz/creator image or site default, url), JSON-LD (`Quiz` / `Person`), HTML-escaped. Implement as a Spring controller that reads the React build's index.html (path from config `app.frontend.index-path`; if absent, return a minimal HTML with the tags and a script redirect) — dev keeps CRA dev server; document how the proxy routes these paths in production (Phase 15). `GET /sitemap.xml` (home, explore, static public pages, every public quiz and active creator page, lastmod YYYY-MM-DD), `GET /robots.txt` (allow public, disallow /api, /admin, /college, /manage, sitemap link). React also sets document.title/description client-side.

## 5. Frontend
- Route conflict: legacy protected `/quiz/*` (UserQuizzesPage) moves to `/quizzes/*` style route (keep `/quiz` and `/quiz/` (exact, no slug) redirecting to the existing list for logged-in users so nothing breaks); `/quiz/:slug` = public landing page (works logged in or out, inside the public site layout).
- Landing page (modern, matches Phase 3 public design + Phase 6 quiz card): hero with title, owner (link to creator page), badges (category, difficulty, Free / ₹ price), stat tiles (questions, duration, total marks, pass marks, attempts allowed / used if logged in), instructions, window state with countdown, Start button with exact state (Log in to start / Start quiz / Payment opens soon / Opens on YYYY-MM-DD HH:mm / Attempts used up / Opens with the new exam engine), share (copy link, WhatsApp, native share where available), palette legend preview, related quizzes (same category, 4).
- Explore: real public quizzes, search, category + difficulty + free filters, sort latest/popular, QuizCard grid + table (CollectionView), Load more. Keep existing Explore content blocks.
- Home: Featured / Popular / Latest rows of QuizCard (hide a row when empty).
- Creator page: "Quizzes by {name}" section.
- Builder (Phase 6): public link field with live availability check (`GET /api/org/quizzes/public-slug-available?slug=`), copy link, shown when visibility PUBLIC.
- Admin: "Featured quizzes" screen (search eligible, pin, reorder up/down, unpin) using CollectionView.
- Sign up/login keep `returnTo`.
- Mandatory: verify in a real browser at ≥1280 px and 375 px.

## 6. Tests
Backend: slug uniqueness + collision suffix + history redirect + 30-day rule; public API 404 for draft/private/org/suspended owner/unknown (identical bodies); no answer leakage (assert JSON has no correct/answer fields); explore filters + cursor; popular ordering by last-30-day attempts; featured eligibility + auto-unpin; access: logged-in non-member can take free public quiz, paid → PAYMENT_REQUIRED, window/attempts; meta HTML escaped (title with `<script>`); sitemap contains only public items; robots. Frontend RTL: landing page states (each Start state), share, explore filters, home rows, featured admin, returnTo after login. Real-app boot with scheduling ON on it_test.
