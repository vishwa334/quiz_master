package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.services.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * The state changes of a payment that every source shares (the Stripe webhook, the demo confirmation, an admin refund). Callers hold the
 * payment row locked, so two events of one payment run one after the other. Every change is audited in the same transaction and queues
 * its email there too.
 */
@Service
public class PaymentLedger {

    private final PaymentRepository payments;
    private final QuizRepository quizzes;
    private final EarningsLedger earnings;
    private final PayoutService payouts;
    private final PaymentEmails emails;
    private final AuditService audit;

    public PaymentLedger(PaymentRepository payments, QuizRepository quizzes, EarningsLedger earnings, PayoutService payouts,
                         PaymentEmails emails, AuditService audit) {
        this.payments = payments;
        this.quizzes = quizzes;
        this.earnings = earnings;
        this.payouts = payouts;
        this.emails = emails;
        this.audit = audit;
    }

    /**
     * The money arrived: PAID, the entitlement starts, the creator's earning is opened, the receipt is emailed. Idempotent: a payment that
     * was already received is left alone. A second payment of the same person for the same quiz (an old checkout paid late) cannot become
     * PAID because the person already owns the quiz; it is audited as PAYMENT_DUPLICATE and left for an admin to refund at the gateway.
     *
     * @return true when this call changed the payment to PAID
     */
    @Transactional
    public boolean markPaid(Payment p, String paymentIntentId) {
        if (p.getStatus().received()) return false;
        if (payments.hasEntitlement(p.getUserId(), p.getQuizId())) {
            audit.record(null, null, AuditAction.PAYMENT_DUPLICATE, "PAYMENT", p.getId(), "ref=" + p.getPublicRef() + ", already owned");
            return false;
        }
        if (paymentIntentId != null && !paymentIntentId.isBlank() && p.getGatewayPaymentIntentId() == null) p.setGatewayPaymentIntentId(paymentIntentId);
        p.moveTo(PaymentStatus.PAID);
        p.setPaidAt(Instant.now());
        p.setFailureReason(null);
        payments.saveAndFlush(p);
        Quiz quiz = quizzes.findById(p.getQuizId()).orElse(null);
        audit.record(p.getGateway() == GatewayType.DEMO ? p.getUserId() : null, quiz == null ? null : quiz.getOwnerOrganisationId(), AuditAction.PAYMENT_PAID,
                "PAYMENT", p.getId(), "ref=" + p.getPublicRef() + ", paise=" + p.getAmountPaise() + ", gateway=" + p.getGateway()
                        + ", commissionRate=" + p.getCommissionRate().toPlainString() + ", commissionPaise=" + p.getCommissionPaise());
        boolean ready = p.getSellerUserId() != null && payouts.ready(p.getSellerUserId());
        var earning = earnings.open(p, ready);
        if (earning.isPresent() && earning.get().getStatus() == EarningStatus.HELD && ready) {
            // The creator became ready after the checkout was created: pay the held earning out now.
            payouts.destinationFor(p.getSellerUserId()).ifPresent(account -> earnings.release(p.getSellerUserId(), account));
        }
        emails.succeeded(p, quiz == null ? "your quiz" : quiz.getTitle());
        return true;
    }

    /** The buyer's attempt failed at the gateway. Only an open checkout moves to FAILED (a received payment is never downgraded). */
    @Transactional
    public boolean markFailed(Payment p, String reason) {
        if (!p.getStatus().open()) return false;
        p.moveTo(PaymentStatus.FAILED);
        p.setFailureReason(reason == null ? null : reason.length() > 500 ? reason.substring(0, 500) : reason);
        payments.save(p);
        audit.record(null, null, AuditAction.PAYMENT_FAILED, "PAYMENT", p.getId(), "ref=" + p.getPublicRef());
        emails.failed(p, quizTitle(p), reason);
        return true;
    }

    /** The checkout expired or was replaced. Only an open checkout moves to CANCELLED. */
    @Transactional
    public boolean markCancelled(Payment p, String reason) {
        if (!p.getStatus().open()) return false;
        p.moveTo(PaymentStatus.CANCELLED);
        p.setFailureReason(reason);
        payments.save(p);
        audit.record(null, null, AuditAction.PAYMENT_CANCELLED, "PAYMENT", p.getId(), "ref=" + p.getPublicRef());
        return true;
    }

    /** Books a refund that the gateway has done: the payment's refunded total and state, and the creator's earning. */
    @Transactional
    public void applyRefund(Payment p, Refund r) {
        long total = p.getRefundedPaise() + r.getAmountPaise();
        p.setRefundedPaise(total);
        p.moveTo(total >= p.getAmountPaise() ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED);
        payments.saveAndFlush(p);
        earnings.onRefund(p);
    }

    /** The creator's share of one more refund of this size (what a released transfer must give back). */
    public long sellerDeltaFor(Payment p, long refundAmountPaise) {
        long before = Money.sellerShareOfRefunded(p.getRefundedPaise(), p.getAmountPaise(), p.getSellerAmountPaise());
        long after = Money.sellerShareOfRefunded(p.getRefundedPaise() + refundAmountPaise, p.getAmountPaise(), p.getSellerAmountPaise());
        return after - before;
    }

    private String quizTitle(Payment p) {
        return quizzes.findById(p.getQuizId()).map(Quiz::getTitle).orElse("your quiz");
    }
}
