package com.project.quizmasterbackend.payments;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** The JSON shapes of the payment APIs. Money is always whole paise; gateway ids and keys are never exposed. */
public final class PaymentViews {

    private PaymentViews() {
    }

    /** What the payment page needs before checkout: which gateway is active (a DEMO badge) and the currency. */
    public record Config(GatewayType gateway, boolean demo, String currency) {
    }

    /** gateway DEMO: completed=false, the buyer confirms with POST /api/payments/demo/{ref}/complete. STRIPE: redirect to checkoutUrl. */
    public record Checkout(String paymentRef, GatewayType gateway, String checkoutUrl, boolean completed, PaymentStatus status,
                           long amountPaise, String currency) {
    }

    public record RefundView(long id, long amountPaise, String reason, RefundStatus status, RefundOrigin origin, String decisionNote,
                             boolean overrideAfterAttempt, Instant requestedAt, Instant decidedAt, Instant processedAt, String failureReason) {
    }

    public record PaymentView(String ref, long quizId, String quizTitle, String quizSlug, long amountPaise, String currency, GatewayType gateway,
                              PaymentStatus status, long refundedPaise, Instant createdAt, Instant paidAt, String failureReason,
                              boolean receiptAvailable, boolean canRequestRefund, boolean refundRequested, List<RefundView> refunds) {
    }

    /** The admin's view adds who bought, who sells and the frozen commission. */
    public record AdminPaymentView(String ref, long quizId, String quizTitle, long buyerId, String buyerName, String buyerEmail,
                                   Long sellerUserId, String sellerName, long amountPaise, String currency, GatewayType gateway,
                                   PaymentStatus status, BigDecimal commissionRate, long commissionPaise, long sellerAmountPaise,
                                   long refundedPaise, Instant createdAt, Instant paidAt, String failureReason, List<RefundView> refunds) {
    }

    public record AdminRefundView(long id, String paymentRef, long quizId, String quizTitle, long buyerId, String buyerName,
                                  long paymentAmountPaise, long paymentRefundedPaise, GatewayType gateway, long amountPaise, String reason,
                                  RefundStatus status, RefundOrigin origin, String decisionNote, boolean overrideAfterAttempt,
                                  boolean attemptSubmitted, Instant requestedAt, Instant decidedAt, Instant processedAt, String failureReason) {
    }

    public record RefundRequest(String reason) {
    }

    public record RefundDecision(Long amountPaise, String note, Boolean overrideAfterAttempt) {
    }

    public record RefundRejection(String note) {
    }

    public record DirectRefund(Long amountPaise, String note, Boolean overrideAfterAttempt) {
    }

    // ---------------------------------------------------------------- creator

    public record EarningTotals(long grossPaise, long commissionPaise, long netPaise, long refundedPaise, long heldPaise,
                                long pendingPaise, long paidOutPaise, long sales) {
    }

    /** Real money and DEMO are always shown apart. */
    public record EarningsSummary(EarningTotals real, EarningTotals demo, GatewayType gateway) {
    }

    public record EarningView(long id, String paymentRef, long quizId, String quizTitle, String buyerName, GatewayType gateway,
                              long grossPaise, long commissionPaise, long netPaise, long refundedPaise, EarningStatus status, Instant at) {
    }

    /** status: NOT_STARTED, PENDING (started, not finished) or READY. */
    public record PayoutAccountView(GatewayType gateway, String status, boolean chargesEnabled, boolean payoutsEnabled,
                                    boolean detailsSubmitted, String accountHint) {
    }

    /** url: the hosted onboarding page (STRIPE); null in DEMO where the account is ready at once. */
    public record OnboardingView(String url, boolean demo, PayoutAccountView account) {
    }

    // ---------------------------------------------------------------- admin

    public record CommissionView(Long sellerUserId, String sellerName, BigDecimal ratePercent, Instant updatedAt, boolean overridden) {
    }

    public record CommissionRequest(BigDecimal ratePercent) {
    }

    public record SettlementView(long id, long sellerUserId, String sellerName, String paymentRef, long amountPaise, GatewayType gateway,
                                 String reference, SettlementStatus status, Instant createdAt) {
    }

    public record FinanceTotals(long payments, long grossPaise, long refundedPaise, long commissionPaise, long creatorNetPaise) {
    }

    /** from/to are inclusive dates (YYYY-MM-DD, Asia/Kolkata). Real and DEMO payments are never added together. */
    public record FinanceSummary(String from, String to, FinanceTotals real, FinanceTotals demo) {
    }
}
