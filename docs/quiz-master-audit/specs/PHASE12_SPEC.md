# Phase 12 spec: LMS — tutorials, blogs, PDF notes (frozen 2026-12-19, workload 20261219-0015)

Never remove existing behaviour; new restrictions are admin settings defaulting to current behaviour. Dates YYYY-MM-DD. Cursor pagination. RBAC on every API/screen. Every change audited. Reuse StorageService (local now, S3 later), media magic-byte checks, categories tree, Phase 7 SEO meta + sitemap, Phase 10 email queue/templates.

## Owner decisions
- Authors: **platform admin** (platform content), **creators** (own content), **college admin** (whole college) and **teachers** (their departments only).
- Visibility: **PUBLIC** (anyone, logged out included, SEO pages) / **COLLEGE** (members of the owning college) / **DEPARTMENT** (selected departments of the owning college). Creators and platform admin: PUBLIC only (creators may also keep DRAFT private). Teachers: DEPARTMENT within their own departments (COLLEGE only if college admin).
- Review: **admin approval for PUBLIC content**: `DRAFT → IN_REVIEW → PUBLISHED | REJECTED(reason)`; `REJECTED → DRAFT`; `PUBLISHED → UNPUBLISHED → DRAFT|PUBLISHED`(re-review if PUBLIC); any → `ARCHIVED`. COLLEGE/DEPARTMENT content: `DRAFT → PUBLISHED` directly. Platform admin's own public items publish directly. Admin take-down (`TAKEN_DOWN` with reason) on any item. Editing a PUBLISHED public item creates a pending revision? → simpler rule: edits to PUBLISHED PUBLIC content move it to IN_REVIEW only if title/body changed; the live version stays visible until approved (store `pending_*` fields or a revision row). Admin setting `requireReviewForPublic` (default true per owner).
- **Free only** (no price fields).

## Coverage rows pulled in
Tutorials, blogs, notes (Module 1 #12); categories/subcategories reuse; teacher tutorials/notes/blogs category-wise; student LMS view/download; LMS events (emails); Module 7 all (rich text, SEO URLs, draft/publish, visibility, search, PDF upload, thumbnail, download stats, replace, unpublish, per-role permissions, secure storage, magic bytes); Tutorial/Blog/LearningNote entities; Learning resources/Tutorials/Blogs/PDF notes pages; Home learning rows; principle 6 content ownership; gap 2026-12-18 question images for college staff (reuse storage, quota per org, same checks as creators).

## 1. Data (V17; never edit V1–V16)
- `learning_item` (id, kind `TUTORIAL|BLOG|NOTE`, owner_type `PLATFORM|CREATOR|COLLEGE`, organisation_id, author_user_id, title ≤ 200, slug unique per kind platform-wide (PUBLIC) with slug history, summary ≤ 500, body_html (sanitised, TUTORIAL/BLOG), category_id (subject/subcategory), tags (text[] or join table), cover_media_id, difficulty (TUTORIAL), reading_minutes (computed), visibility, status, review_note, submitted_at, published_at, taken_down_reason, view_count, download_count (NOTE), created/updated, version).
- `learning_item_department` (item_id, department_id).
- `learning_item_quiz` (item_id, quiz_id) — related quizzes (only quizzes visible to the same audience).
- `learning_note_file` (item_id pk, storage_key, original_name, size_bytes, page_count, thumbnail_media_id, sha256, uploaded_at, replaced_count). PDF only, magic bytes `%PDF-`, max 20 MB (admin setting), thumbnail from first page (PDFBox or OpenPDF-compatible renderer; if rendering fails, generic icon).
- `learning_item_revision` (pending edits of published public items) or pending columns — agent chooses, documents.
- `learning_download` (item_id, user_id nullable, at) for stats (or counter + daily aggregate; must be cheap).
- Full-text search: Postgres `tsvector` generated column on title+summary+body text with GIN index.
- Media for college staff: allow COLLEGE_ADMIN/TEACHER uploads into `media_asset` owned by their organisation (quota admin setting, default 500 MB per college); question images for college questions.

## 2. API
- Author: `/api/learning/items` (POST create, GET mine ?kind&status&cursor), `/api/learning/items/{id}` (GET/PUT/DELETE draft only), `POST .../{id}/submit`, `.../publish` (direct where allowed), `.../unpublish`, `.../archive`, `PUT .../{id}/file` (multipart PDF; replace keeps stats), `PUT .../{id}/cover`.
- Admin review: `GET /api/admin/learning/review?cursor`, `POST /api/admin/learning/{id}/approve`, `.../reject {reason}`, `.../take-down {reason}`, `.../restore`; `GET /api/admin/learning/items?filters&cursor`.
- Reader (public + member, visibility enforced; non-visible → 404): `GET /api/public/learning?kind&category&q&sort=latest|popular&cursor`, `GET /api/public/learning/{kind}/{slug}`, `GET /api/learning/feed` (member: public + own college + own departments), `GET /api/learning/items/{id}/download` (NOTE; streams; counts download; PUBLIC notes downloadable logged-out — admin setting `requireLoginForNoteDownload` default false), view counting (debounced per session/IP).
- Home: `GET /api/public/learning/home` (categories with counts, latest tutorials/blogs, popular notes).
- SEO: server-rendered meta for `/learn/{tutorial|blog|note}/{slug}` and sitemap entries (extend Phase 7 mechanism).
- Emails (non-critical opt-out category LEARNING_REVIEW? — no: author notifications are critical for authors): `learning-submitted` (to admins), `learning-approved`, `learning-rejected`, `learning-taken-down`.
- Rich text sanitiser: jsoup Safelist (or OWASP) server-side allowing headings, lists, links (http/https/mailto, rel=nofollow noopener), images from own media URLs, code/pre, tables, blockquote; strip scripts/styles/event handlers/iframes (allow YouTube embeds only via a dedicated `videoUrl` field, not raw HTML).

## 3. Frontend
- Author studio `/studio/learning` (CollectionView Grid/Table: kind, status, visibility filters) for creators, college admin, teachers, platform admin; editor per kind: title, summary, category, tags, cover, visibility (only allowed options), departments picker, related quizzes, rich-text editor (sanitised again client-side with DOMPurify for preview), PDF upload with progress + replace, status actions (Save draft / Submit for review / Publish / Unpublish / Archive), rejection reason banner.
- Admin review queue `/admin/learning/review` with preview, approve / reject (ReasonModal) / take down; admin all-items list.
- Public: `/learn` hub (categories, latest tutorials & blogs, popular notes, search), `/learn/tutorials`, `/learn/blogs`, `/learn/notes` lists (CollectionView), detail pages `/learn/{kind}/{slug}` (related quizzes, download for notes, share).
- Member: "Learning" nav entry → feed (public + college + department content) with filters.
- Home page: learning rows (admin site content can hide them — default shown).
- Question editor: image upload now available to college staff.
- 375 px + 1366 px; reuse components/ui; new card design; never await browser permission APIs without timeout.

## 4. Tests
Backend: role × visibility matrix for create/publish/read/download (404 for not visible); teacher limited to own departments; review state machine incl. edits of published public items; sanitiser strips XSS vectors; PDF magic bytes, size limit, replace keeps stats, thumbnail fallback; search; slug uniqueness/history; download counting; public endpoints logged out; sitemap/meta contain public items only; emails queued once; college staff media upload + quota; V17 migration test. Frontend: studio list + editor per kind, visibility options per role, submit/publish actions, review queue approve/reject, public hub + detail + download, member feed, home rows.
