# Phase 11 spec: Payments & monetisation (frozen 2026-12-19, workload 20261219-0014)

Never remove existing behaviour; new restrictions are admin settings defaulting to current behaviour. Money in integer paise (`price_paise` already on quizzes), currency INR. Dates YYYY-MM-DD. Cursor pagination. RBAC everywhere. Every money action audited.

## Owner decisions
- Gateway: **Stripe + DEMO fallback**. `PaymentGateway` interface chosen at startup: STRIPE when `STRIPE_SECRET_KEY` + `STRIPE_WEBHOOK_SECRET` set; else DEMO. DEMO refused at startup when `APP_ENV=production`; startup warning in DEMO.
- Commission: platform **default %** (admin setting, default 20.00) + **per-creator override**; rate frozen on each payment.
- Sellers: **individual creators only**. College quizzes stay free (price forced 0 for COLLEGE-owned; existing behaviour); platform-owned quizzes may be paid (earnings to platform, commission 100%).
- Payouts: **Stripe Connect now** (Express accounts, hosted onboarding/KYC, destination charges with `application_fee_amount` = commission, `transfer_data.destination` = creator account). If creator not onboarded (`charges_enabled=false`): creator cannot **publish** a paid quiz when gateway=STRIPE; earnings of already-sold items held (`creator_earning.status=HELD`) until onboarded. In DEMO: Connect onboarding simulated ("Connect (demo)" marks account ready), no money.
- Refunds: **admin-only, full or partial**. Student requests with reason (≤ 1000 chars); blocked after attempt submitted unless admin override flag with reason. Stripe refund via API (`reverse_transfer=true`, `refund_application_fee` proportional); earnings reduced.
- Cloudflare email adapter: implement `CLOUDFLARE` provider per specs/PHASE4_SPEC.md §2.6, not configured (needs owner credentials); unit-test with mocked HTTP.

## Coverage rows pulled in
Subscriptions and payments (per-quiz now; subscription model evaluated → recommendation note only); creator earnings and commissions; refunds and transactions; paid or free quizzes; earnings reports, payment details; status/history/failed/refunds/transaction ids/receipts; webhook verification, idempotency, duplicate prevention, backend verification; configurable commission, earnings, settlements, refund deductions; marketplace split payouts, KYC (Stripe Connect); payment events + receipts (email, PDF); audit trail financial; Payment/Transaction/Refund/CreatorEarning/Commission/Settlement entities; financial accuracy principle 4; agreement B.

## 1. Data (V16; never edit V1–V15)
- `payment` (id, public_ref unique `QP-XXXX-XXXX`, user_id, quiz_id, seller_user_id nullable (null = platform), amount_paise, currency, gateway `STRIPE|DEMO`, status `CREATED→PENDING→PAID|FAILED|CANCELLED`, `PAID→PARTIALLY_REFUNDED|REFUNDED`, gateway_session_id, gateway_payment_intent_id unique nullable, commission_rate (numeric 5,2), commission_paise, seller_amount_paise, idempotency_key unique, created_at, paid_at, failure_reason). Unique: one PAID/PARTIALLY_REFUNDED entitlement per (user, quiz); one open CREATED/PENDING per (user, quiz) reused.
- `payment_event` (id, payment_id, gateway_event_id unique, type, payload_hash, received_at) — webhook idempotency.
- `refund` (id, payment_id, amount_paise, reason, status `REQUESTED→APPROVED→PROCESSED|FAILED`, `REQUESTED→REJECTED`, requested_by, decided_by, decision_note, override_after_attempt bool, gateway_refund_id, timestamps). Sum of processed ≤ payment amount (enforced).
- `creator_earning` (id, payment_id unique, seller_user_id, gross_paise, commission_paise, net_paise, refunded_paise, status `HELD|PENDING|AVAILABLE|PAID_OUT|REVERSED`, timestamps).
- `commission_config` (id, seller_user_id nullable unique (null = platform default), rate, updated_by, updated_at) + history via audit.
- `payout_account` (seller_user_id pk, gateway, stripe_account_id, charges_enabled, payouts_enabled, details_submitted, updated_at).
- `settlement` (id, seller_user_id, amount_paise, gateway_transfer_id or reference, status, created_at) — Connect transfers recorded from webhooks (`transfer.created`/`payout.paid` where available) and DEMO simulated.
- Indexes for user, seller, status, created_at (cursor).
- Existing quizzes keep price; COLLEGE-owned with price > 0 → reported, not changed (list in migration_issue).

## 2. API
- `POST /api/quizzes/{id}/checkout` (student/public user) → {paymentRef, gateway, checkoutUrl (STRIPE) | completed (DEMO)}; price from DB; free/already-entitled → 409 `ALREADY_ENTITLED` / `NOT_PAID_QUIZ`; idempotency key per (user, quiz, open payment).
- `POST /api/payments/demo/{ref}/complete` (owner of payment, DEMO only, 404 otherwise).
- `POST /api/payments/stripe/webhook` (public, raw body, Stripe-Signature verified; handles `checkout.session.completed`, `checkout.session.expired`, `payment_intent.payment_failed`, `charge.refunded`, `account.updated`, `transfer.created`); duplicate events ignored (200).
- `GET /api/payments/{ref}` (owner/admin; poll after redirect), `GET /api/me/payments?cursor`, `GET /api/payments/{ref}/receipt.pdf`.
- Entitlement: attempt start / exam window for paid quiz requires PAID or PARTIALLY_REFUNDED payment (fully REFUNDED revokes) → 402-style 409 `PAYMENT_REQUIRED`; staff/owner exempt.
- Refunds: `POST /api/payments/{ref}/refund-requests {reason}`; admin `GET /api/admin/refunds?status&cursor`, `POST /api/admin/refunds/{id}/approve {amountPaise, note, overrideAfterAttempt}`, `.../reject {note}`; admin direct refund `POST /api/admin/payments/{ref}/refund`.
- Creator: `GET /api/creator/earnings/summary`, `GET /api/creator/earnings?cursor`, `POST /api/creator/payout-account/onboarding-link` (STRIPE Express account link; DEMO simulates), `GET /api/creator/payout-account`.
- Admin: `GET /api/admin/payments?status&gateway&cursor`, `GET /api/admin/finance/summary?from&to` (gross, commission, net, refunds; DEMO excluded and shown separately), `GET/PUT /api/admin/commission/default`, `GET/PUT/DELETE /api/admin/commission/creators/{userId}`, `GET /api/admin/settlements?cursor`, CSV export of payments.
- Quiz publish: paid creator quiz under STRIPE requires onboarded payout account → 409 `PAYOUT_ACCOUNT_REQUIRED`.
- Emails (Phase 10 queue/templates, critical, PDF receipt attached): payment-succeeded (receipt), payment-failed, refund-processed, refund-rejected, payout-account-ready.

## 3. Frontend
- Quiz landing/detail: price + Buy; DEMO badge + "Purchase (demo)"; STRIPE redirects to checkoutUrl; `/payments/:ref/return` polls status → success/failure page with Start quiz.
- `/my-purchases` (CollectionView Grid/Table): status, receipt download, refund request (ReasonModal), refund status.
- Creator: Earnings page (summary cards + list, DEMO marked), payout account card with "Connect payouts with Stripe" / status; publish error message for PAYOUT_ACCOUNT_REQUIRED.
- Admin: Payments (filters, CSV), Refunds queue (approve full/partial with override toggle, reject), Commission (default + per-creator overrides), Finance summary (date range), Settlements.
- Fix any hard-coded "coming soon" payment placeholders. 375 px + 1366 px. Reuse components/ui.

## 4. Tests
Backend: price from DB; idempotent checkout; DEMO flow end to end; webhook signature valid/invalid, duplicate event ignored, out-of-order events; entitlement enforced + refund revokes; commission frozen with default and override; refund rules (after attempt blocked w/o override, partial sums ≤ amount, earnings reduced); Connect publish guard + HELD earnings; DEMO refused in production profile; finance summary excludes DEMO; receipts PDF; Cloudflare adapter mocked; V16 migration test. Stripe calls behind an interface mocked in tests (no network). Frontend: buy (demo + stripe redirect), return page polling, purchases + refund request, earnings + connect, admin refunds/commission/finance.
