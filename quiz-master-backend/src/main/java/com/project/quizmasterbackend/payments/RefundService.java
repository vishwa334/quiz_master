package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Refunds, decided by an admin only. A student asks with a reason; the admin approves (the full remaining amount or less) or rejects. A refund
 * is blocked once the student has handed in an attempt, unless the admin sets the override flag and writes why. The total of processed and
 * approved refunds can never pass the amount paid (checked with the payment row locked, and by a database constraint). The gateway is called
 * outside any transaction: the refund is first APPROVED (so its amount is reserved), then PROCESSED or FAILED. A processed refund lowers the
 * creator's earning in proportion, takes the buyer's entitlement away when it refunds everything, and emails the buyer.
 */
@Service
public class RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);
    static final int MAX_TEXT = 1000;

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final QuizRepository quizzes;
    private final PaymentViewBuilder views;
    private final PaymentLedger ledger;
    private final EarningsLedger earnings;
    private final PaymentGateway gateway;
    private final PaymentEmails emails;
    private final AuditService audit;
    private final TransactionTemplate tx;

    public RefundService(PaymentRepository payments, RefundRepository refunds, QuizRepository quizzes, PaymentViewBuilder views, PaymentLedger ledger,
                         EarningsLedger earnings, PaymentGateway gateway, PaymentEmails emails, AuditService audit, PlatformTransactionManager txManager) {
        this.payments = payments;
        this.refunds = refunds;
        this.quizzes = quizzes;
        this.views = views;
        this.ledger = ledger;
        this.earnings = earnings;
        this.gateway = gateway;
        this.emails = emails;
        this.audit = audit;
        this.tx = new TransactionTemplate(txManager);
    }

    // ---------------------------------------------------------------- student

    public PaymentViews.RefundView request(String ref, long userId, String reason) {
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) throw new FieldValidationException("reason", "Tell us why you want a refund");
        if (text.length() > MAX_TEXT) throw new FieldValidationException("reason", "The reason can be at most " + MAX_TEXT + " characters");
        return tx.execute(s -> {
            Payment p = payments.lockByPublicRef(ref).orElseThrow(() -> new NotFoundException("Payment", ref));
            if (p.getUserId() != userId) throw new NotFoundException("Payment", ref);
            if (!p.getStatus().entitles() || p.refundableRemaining() <= 0) {
                throw new ApiException(HttpStatus.CONFLICT, "NOT_REFUNDABLE", "This payment cannot be refunded.");
            }
            if (refunds.findByPaymentIdAndStatus(p.getId(), RefundStatus.REQUESTED).isPresent() || refunds.approvedInFlight(p.getId()) > 0) {
                throw new ApiException(HttpStatus.CONFLICT, "REFUND_ALREADY_REQUESTED", "A refund request for this payment is already waiting.");
            }
            Refund r = new Refund();
            r.setPaymentId(p.getId());
            r.setAmountPaise(p.refundableRemaining());
            r.setReason(text);
            r.setOrigin(RefundOrigin.REQUEST);
            r.setRequestedBy(userId);
            r = refunds.save(r);
            audit.record(userId, ownerOrg(p), AuditAction.REFUND_REQUESTED, "PAYMENT", p.getId(), "ref=" + p.getPublicRef() + ", refund=" + r.getId());
            return PaymentViewBuilder.refundView(r);
        });
    }

    // ---------------------------------------------------------------- admin

    public CursorPage<PaymentViews.AdminRefundView> list(RefundStatus status, Long cursor, int limit) {
        return tx.execute(s -> {
            Specification<Refund> spec = (root, q, cb) -> status == null ? null : cb.equal(root.get("status"), status);
            List<Refund> rows = CursorPaging.fetch(refunds, spec, cursor, limit);
            return CursorPaging.page(rows, limit, Refund::getId, this::adminViews);
        });
    }

    public PaymentViews.AdminRefundView approve(long refundId, Long amountPaise, String note, boolean override, long adminId) {
        tx.executeWithoutResult(s -> {
            long paymentId = refunds.paymentIdOf(refundId).orElseThrow(() -> new NotFoundException("Refund", refundId));
            Payment p = payments.lockById(paymentId).orElseThrow();
            Refund r = refunds.findById(refundId).orElseThrow();
            if (r.getStatus() != RefundStatus.REQUESTED) throw invalidMove(r);
            approveLocked(p, r, amountPaise == null ? r.getAmountPaise() : amountPaise, note, override, adminId);
        });
        return process(refundId, adminId);
    }

    public PaymentViews.AdminRefundView directRefund(String ref, Long amountPaise, String note, boolean override, long adminId) {
        Long refundId = tx.execute(s -> {
            Payment p = payments.lockByPublicRef(ref).orElseThrow(() -> new NotFoundException("Payment", ref));
            if (!p.getStatus().entitles()) throw new ApiException(HttpStatus.CONFLICT, "NOT_REFUNDABLE", "This payment cannot be refunded.");
            long remaining = p.refundableRemaining() - refunds.approvedInFlight(p.getId());
            Refund r = new Refund();
            r.setPaymentId(p.getId());
            r.setAmountPaise(amountPaise == null ? Math.max(remaining, 1) : amountPaise);
            r.setReason(note == null || note.isBlank() ? "Refund made by an admin" : clip(note.trim()));
            r.setOrigin(RefundOrigin.ADMIN);
            r.setRequestedBy(adminId);
            r = refunds.save(r);
            audit.record(adminId, ownerOrg(p), AuditAction.REFUND_REQUESTED, "PAYMENT", p.getId(), "ref=" + p.getPublicRef() + ", refund=" + r.getId() + ", direct");
            approveLocked(p, r, r.getAmountPaise(), note, override, adminId);
            return r.getId();
        });
        return process(refundId, adminId);
    }

    public PaymentViews.AdminRefundView reject(long refundId, String note, long adminId) {
        String text = note == null ? "" : note.trim();
        if (text.isEmpty()) throw new FieldValidationException("note", "Tell the student why the refund is not approved");
        if (text.length() > MAX_TEXT) throw new FieldValidationException("note", "The note can be at most " + MAX_TEXT + " characters");
        return tx.execute(s -> {
            long paymentId = refunds.paymentIdOf(refundId).orElseThrow(() -> new NotFoundException("Refund", refundId));
            Payment p = payments.lockById(paymentId).orElseThrow();
            Refund r = refunds.findById(refundId).orElseThrow();
            if (r.getStatus() != RefundStatus.REQUESTED) throw invalidMove(r);
            r.moveTo(RefundStatus.REJECTED);
            r.setDecidedBy(adminId);
            r.setDecidedAt(Instant.now());
            r.setDecisionNote(text);
            refunds.save(r);
            audit.record(adminId, ownerOrg(p), AuditAction.REFUND_REJECTED, "PAYMENT", p.getId(), "ref=" + p.getPublicRef() + ", refund=" + r.getId());
            emails.refundRejected(p, r, quizTitle(p));
            return adminViews(List.of(r)).get(0);
        });
    }

    // ---------------------------------------------------------------- shared

    /** Checks the rules and moves the refund to APPROVED (the payment row is locked by the caller). */
    private void approveLocked(Payment p, Refund r, long amount, String note, boolean override, long adminId) {
        if (!p.getStatus().entitles()) throw new ApiException(HttpStatus.CONFLICT, "NOT_REFUNDABLE", "This payment cannot be refunded.");
        long remaining = p.refundableRemaining() - refunds.approvedInFlight(p.getId());
        if (amount <= 0) throw new FieldValidationException("amountPaise", "The refund amount must be more than zero");
        if (amount > remaining) {
            throw new FieldValidationException("amountPaise", "The refund can be at most " + Money.plain(Math.max(remaining, 0)) + " (what is left of the payment)");
        }
        String text = note == null ? "" : note.trim();
        if (text.length() > MAX_TEXT) throw new FieldValidationException("note", "The note can be at most " + MAX_TEXT + " characters");
        boolean attempted = views.attemptSubmitted(p.getUserId(), p.getQuizId());
        if (attempted && !override) {
            throw new ApiException(HttpStatus.CONFLICT, "ATTEMPT_ALREADY_SUBMITTED",
                    "The student has already handed in an attempt. Approve with the override option and a reason to refund anyway.");
        }
        if (attempted && text.isEmpty()) throw new FieldValidationException("note", "Write why the refund is allowed after an attempt");
        r.moveTo(RefundStatus.APPROVED);
        r.setAmountPaise(amount);
        r.setDecidedBy(adminId);
        r.setDecidedAt(Instant.now());
        r.setDecisionNote(text.isEmpty() ? null : text);
        r.setOverrideAfterAttempt(attempted && override);
        refunds.saveAndFlush(r);
        audit.record(adminId, ownerOrg(p), AuditAction.REFUND_APPROVED, "PAYMENT", p.getId(),
                "ref=" + p.getPublicRef() + ", refund=" + r.getId() + ", paise=" + amount + (attempted ? ", overrideAfterAttempt" : ""));
    }

    /** Sends an APPROVED refund to the gateway (outside any transaction) and books the outcome. */
    private PaymentViews.AdminRefundView process(long refundId, long adminId) {
        Refund r = refunds.findById(refundId).orElseThrow();
        Payment p = payments.findById(r.getPaymentId()).orElseThrow();
        String gatewayRefundId;
        try {
            gatewayRefundId = sendToGateway(p, r);
        } catch (PaymentGateway.GatewayException e) {
            log.warn("Refund {} failed at the gateway: {}", refundId, e.getMessage());
            tx.executeWithoutResult(s -> {
                Refund locked = refunds.findById(refundId).orElseThrow();
                locked.moveTo(RefundStatus.FAILED);
                locked.setFailureReason(clip(e.getMessage(), 500));
                locked.setProcessedAt(Instant.now());
                refunds.save(locked);
                audit.record(adminId, null, AuditAction.REFUND_FAILED, "PAYMENT", p.getId(), "ref=" + p.getPublicRef() + ", refund=" + refundId);
            });
            throw new ApiException(HttpStatus.BAD_GATEWAY, "REFUND_GATEWAY_ERROR", "The payment provider could not process the refund. The payment was not changed.");
        }
        return tx.execute(s -> {
            Payment locked = payments.lockById(p.getId()).orElseThrow();
            Refund done = refunds.findById(refundId).orElseThrow();
            done.moveTo(RefundStatus.PROCESSED);
            done.setGatewayRefundId(gatewayRefundId);
            done.setProcessedAt(Instant.now());
            refunds.save(done);
            ledger.applyRefund(locked, done);
            audit.record(adminId, ownerOrg(locked), AuditAction.REFUND_PROCESSED, "PAYMENT", locked.getId(),
                    "ref=" + locked.getPublicRef() + ", refund=" + refundId + ", paise=" + done.getAmountPaise() + ", status=" + locked.getStatus());
            emails.refundProcessed(locked, done, quizTitle(locked));
            return adminViews(List.of(done)).get(0);
        });
    }

    private String sendToGateway(Payment p, Refund r) {
        if (p.getGateway() == GatewayType.DEMO) return "demo_re_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        if (gateway.type() != GatewayType.STRIPE) throw new PaymentGateway.GatewayException("This payment was made with Stripe, which is not configured now");
        if (p.getGatewayPaymentIntentId() == null) throw new PaymentGateway.GatewayException("The payment has no gateway reference");
        String id = gateway.refund(new PaymentGateway.RefundCommand(p.getGatewayPaymentIntentId(), r.getAmountPaise(), "refund-" + r.getId(),
                p.getDestinationAccountId() != null)).refundId();
        // An earning that was released with a separate transfer (the creator was not ready at the time of sale) gives its share back.
        earnings.releasedTransferOf(p).ifPresent(transfer -> {
            long back = ledger.sellerDeltaFor(p, r.getAmountPaise());
            if (back > 0) gateway.reverseTransfer(transfer, back, "reverse-" + r.getId());
        });
        return id;
    }

    private List<PaymentViews.AdminRefundView> adminViews(List<Refund> page) {
        Map<Long, Payment> byId = new java.util.HashMap<>();
        payments.findAllById(page.stream().map(Refund::getPaymentId).distinct().toList()).forEach(p -> byId.put(p.getId(), p));
        Map<Long, Quiz> quizById = views.quizzesOf(byId.values().stream().map(Payment::getQuizId).toList());
        Map<Long, User> users = views.usersOf(byId.values().stream().map(Payment::getUserId).toList());
        return page.stream().map(r -> {
            Payment p = byId.get(r.getPaymentId());
            Quiz q = quizById.get(p.getQuizId());
            User u = users.get(p.getUserId());
            boolean attempted = r.getStatus() == RefundStatus.REQUESTED && views.attemptSubmitted(p.getUserId(), p.getQuizId());
            return new PaymentViews.AdminRefundView(r.getId(), p.getPublicRef(), p.getQuizId(), q == null ? null : q.getTitle(), p.getUserId(),
                    u == null ? null : CommissionService.displayName(u), p.getAmountPaise(), p.getRefundedPaise(), p.getGateway(), r.getAmountPaise(),
                    r.getReason(), r.getStatus(), r.getOrigin(), r.getDecisionNote(), r.isOverrideAfterAttempt(), attempted,
                    r.getRequestedAt(), r.getDecidedAt(), r.getProcessedAt(), r.getFailureReason());
        }).toList();
    }

    private Long ownerOrg(Payment p) {
        return quizzes.findById(p.getQuizId()).map(Quiz::getOwnerOrganisationId).orElse(null);
    }

    private String quizTitle(Payment p) {
        return quizzes.findById(p.getQuizId()).map(Quiz::getTitle).orElse("your quiz");
    }

    private static ApiException invalidMove(Refund r) {
        return new ApiException(HttpStatus.CONFLICT, "INVALID_TRANSITION", "A " + r.getStatus() + " refund cannot be decided again.");
    }

    private static String clip(String s) {
        return clip(s, MAX_TEXT);
    }

    private static String clip(String s, int max) {
        return s == null ? null : s.length() > max ? s.substring(0, max) : s;
    }
}
