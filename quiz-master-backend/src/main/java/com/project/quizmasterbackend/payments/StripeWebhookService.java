package com.project.quizmasterbackend.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.services.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Handles the gateway's webhook calls. The signature is checked against the raw bytes first (a bad one is a 400 and nothing is read). Each
 * event id is recorded in the same transaction as its effect, so a repeated delivery is ignored (answered 200) and a failure rolls the record
 * back so the gateway retries. Events can arrive in any order: a late "failed" never downgrades a received payment, a late "paid" repairs a
 * payment that was marked failed or cancelled, and an event whose payment is not paid yet is answered 503 so the gateway delivers it again.
 * Only a hash of the payload is kept; payloads and keys are never logged.
 */
@Service
public class StripeWebhookService {

    private static final Logger log = LoggerFactory.getLogger(StripeWebhookService.class);

    private final PaymentGateway gateway;
    private final PaymentRepository payments;
    private final PaymentEventRepository events;
    private final RefundRepository refunds;
    private final PaymentLedger ledger;
    private final PayoutService payouts;
    private final EarningsLedger earnings;
    private final PaymentEmails emails;
    private final QuizRepository quizzes;
    private final AuditService audit;
    private final TransactionTemplate tx;

    public StripeWebhookService(PaymentGateway gateway, PaymentRepository payments, PaymentEventRepository events, RefundRepository refunds,
                                PaymentLedger ledger, PayoutService payouts, EarningsLedger earnings, PaymentEmails emails, QuizRepository quizzes,
                                AuditService audit, PlatformTransactionManager txManager) {
        this.gateway = gateway;
        this.payments = payments;
        this.events = events;
        this.refunds = refunds;
        this.ledger = ledger;
        this.payouts = payouts;
        this.earnings = earnings;
        this.emails = emails;
        this.quizzes = quizzes;
        this.audit = audit;
        this.tx = new TransactionTemplate(txManager);
    }

    /** @return true when the event was processed now, false when it had been processed before */
    public boolean handle(byte[] rawBody, String signatureHeader) {
        if (gateway.type() != GatewayType.STRIPE) throw new NotFoundException("Webhook", "none");
        PaymentGateway.GatewayEvent event;
        try {
            event = gateway.verifyWebhook(rawBody, signatureHeader);
        } catch (PaymentGateway.InvalidSignatureException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SIGNATURE", "The webhook signature is not valid.");
        }
        String hash = sha256(rawBody);
        Boolean fresh = tx.execute(s -> {
            if (events.insertIfNew(event.id(), trim(event.type(), 80), hash) == 0) return false;
            Optional<Payment> p = dispatch(event);
            p.ifPresent(x -> events.attach(event.id(), x.getId()));
            return true;
        });
        return Boolean.TRUE.equals(fresh);
    }

    /** Returns the payment the event concerned, if any (for the event record). */
    private Optional<Payment> dispatch(PaymentGateway.GatewayEvent e) {
        JsonNode o = e.object();
        return switch (e.type()) {
            case "checkout.session.completed", "checkout.session.async_payment_succeeded" -> sessionPaid(e.type(), o);
            case "checkout.session.expired" -> sessionExpired(o);
            case "checkout.session.async_payment_failed", "payment_intent.payment_failed" -> paymentFailed(o);
            case "charge.refunded" -> chargeRefunded(o);
            case "account.updated" -> {
                payouts.accountUpdated(o.path("id").asText(""), o.path("charges_enabled").asBoolean(false), o.path("payouts_enabled").asBoolean(false),
                        o.path("details_submitted").asBoolean(false));
                yield Optional.empty();
            }
            case "transfer.created" -> transferCreated(o);
            default -> {
                log.debug("Ignoring Stripe event type {}", e.type());
                yield Optional.empty();
            }
        };
    }

    private Optional<Payment> sessionPaid(String type, JsonNode o) {
        Optional<Payment> found = byRef(o.path("client_reference_id").asText(null)).or(() -> bySession(o.path("id").asText(null)));
        if (found.isEmpty()) return unknown("session");
        Payment p = found.get();
        if (!"paid".equals(o.path("payment_status").asText("")) && type.equals("checkout.session.completed")) {
            return Optional.of(p); // a delayed payment method: the "async_payment_succeeded" event confirms it later
        }
        long total = o.path("amount_total").asLong(-1);
        String currency = o.path("currency").asText("");
        if (total != p.getAmountPaise() || !currency.equalsIgnoreCase(p.getCurrency())) {
            p.setFailureReason("The amount paid at the gateway does not match the price; needs an admin");
            payments.save(p);
            audit.record(null, null, AuditAction.PAYMENT_REJECTED_MISMATCH, "PAYMENT", p.getId(), "ref=" + p.getPublicRef() + ", expected=" + p.getAmountPaise() + ", got=" + total);
            return Optional.of(p);
        }
        ledger.markPaid(p, o.path("payment_intent").asText(null));
        return Optional.of(p);
    }

    private Optional<Payment> sessionExpired(JsonNode o) {
        Optional<Payment> found = byRef(o.path("client_reference_id").asText(null)).or(() -> bySession(o.path("id").asText(null)));
        found.ifPresent(p -> ledger.markCancelled(p, "Checkout expired"));
        return found;
    }

    private Optional<Payment> paymentFailed(JsonNode o) {
        // payment_intent.* carries our metadata on the object itself; checkout.session.* carries it as client_reference_id
        String ref = o.path("metadata").path("paymentRef").asText(o.path("client_reference_id").asText(null));
        Optional<Payment> found = byRef(ref);
        found.ifPresent(p -> ledger.markFailed(p, o.path("last_payment_error").path("message").asText("The payment did not go through.")));
        return found;
    }

    private Optional<Payment> chargeRefunded(JsonNode o) {
        Optional<Payment> found = byIntent(o.path("payment_intent").asText(null)).or(() -> byRef(o.path("metadata").path("paymentRef").asText(null)));
        if (found.isEmpty()) return unknown("charge");
        Payment p = found.get();
        if (!p.getStatus().received()) {
            // The refund arrived before the payment's own event: have it delivered again later.
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EVENT_OUT_OF_ORDER", "The payment is not recorded yet; retry later.");
        }
        long stripeTotal = o.path("amount_refunded").asLong(0);
        if (refunds.approvedInFlight(p.getId()) > 0) return Optional.of(p); // our own refund is being booked
        long delta = Math.min(stripeTotal, p.getAmountPaise()) - p.getRefundedPaise();
        if (delta <= 0) return Optional.of(p); // already booked (a refund made in this application)
        Refund r = new Refund();
        r.setPaymentId(p.getId());
        r.setAmountPaise(delta);
        r.setOrigin(RefundOrigin.GATEWAY);
        r.setReason("Refunded outside the application (payment provider dashboard)");
        r.setStatus(RefundStatus.PROCESSED);
        r.setDecidedAt(Instant.now());
        r.setProcessedAt(Instant.now());
        r = refunds.save(r);
        ledger.applyRefund(p, r);
        Quiz quiz = quizzes.findById(p.getQuizId()).orElse(null);
        audit.record(null, quiz == null ? null : quiz.getOwnerOrganisationId(), AuditAction.REFUND_PROCESSED, "PAYMENT", p.getId(),
                "ref=" + p.getPublicRef() + ", paise=" + delta + ", origin=GATEWAY");
        emails.refundProcessed(p, r, quiz == null ? "your quiz" : quiz.getTitle());
        return Optional.of(p);
    }

    private Optional<Payment> transferCreated(JsonNode o) {
        String group = o.path("transfer_group").asText("");
        if (!group.startsWith("group_")) return Optional.empty(); // our own release transfers (group = payment reference) are recorded when made
        Optional<Payment> found = byIntent(group.substring("group_".length()));
        if (found.isEmpty() || !found.get().getStatus().received()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EVENT_OUT_OF_ORDER", "The payment is not recorded yet; retry later.");
        }
        earnings.transferCreated(found.get(), o.path("id").asText(), o.path("amount").asLong(0));
        return found;
    }

    private Optional<Payment> unknown(String what) {
        log.warn("Stripe {} event for a payment we do not have", what);
        return Optional.empty();
    }

    private Optional<Payment> byRef(String ref) {
        if (!PaymentRefs.valid(ref)) return Optional.empty();
        return payments.lockByPublicRef(ref);
    }

    private Optional<Payment> bySession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return Optional.empty();
        return payments.findByGatewaySessionId(sessionId).flatMap(p -> payments.lockById(p.getId()));
    }

    private Optional<Payment> byIntent(String intentId) {
        if (intentId == null || intentId.isBlank()) return Optional.empty();
        return payments.findByGatewayPaymentIntentId(intentId).flatMap(p -> payments.lockById(p.getId()));
    }

    static String sha256(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body == null ? new byte[0] : body));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String trim(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }
}
