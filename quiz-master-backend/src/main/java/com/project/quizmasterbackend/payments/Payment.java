package com.project.quizmasterbackend.payments;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/** One purchase of one quiz by one person. Money is whole paise; the commission rate is frozen when the payment is created. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "payment")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_ref", nullable = false, updatable = false)
    private String publicRef;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "quiz_id", nullable = false, updatable = false)
    private Long quizId;

    /** The creator who is paid; null = the platform's own quiz. */
    @Column(name = "seller_user_id", updatable = false)
    private Long sellerUserId;

    @Column(name = "amount_paise", nullable = false, updatable = false)
    private long amountPaise;

    @Column(name = "currency", nullable = false, updatable = false)
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(name = "gateway", nullable = false, updatable = false)
    private GatewayType gateway;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private PaymentStatus status = PaymentStatus.CREATED;

    @Column(name = "gateway_session_id")
    private String gatewaySessionId;

    @Column(name = "gateway_payment_intent_id")
    private String gatewayPaymentIntentId;

    @Column(name = "checkout_url")
    private String checkoutUrl;

    /** The creator's Stripe account the charge was sent to (destination charge); null = the platform collected it. */
    @Column(name = "destination_account_id")
    private String destinationAccountId;

    @Column(name = "commission_rate", nullable = false, updatable = false)
    private BigDecimal commissionRate;

    @Column(name = "commission_paise", nullable = false, updatable = false)
    private long commissionPaise;

    @Column(name = "seller_amount_paise", nullable = false, updatable = false)
    private long sellerAmountPaise;

    @Column(name = "refunded_paise", nullable = false)
    private long refundedPaise;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "failure_reason")
    private String failureReason;

    /** Moves the state machine (rejects a move it does not allow). */
    public void moveTo(PaymentStatus next) {
        status.requireMoveTo(next);
        status = next;
        updatedAt = Instant.now();
    }

    public long refundableRemaining() {
        return amountPaise - refundedPaise;
    }
}
