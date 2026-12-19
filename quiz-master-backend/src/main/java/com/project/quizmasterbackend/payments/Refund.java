package com.project.quizmasterbackend.payments;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "refund")
public class Refund {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_id", nullable = false, updatable = false)
    private Long paymentId;

    /** What is (or will be) refunded; a student's request carries the full remaining amount, the admin may lower it when approving. */
    @Column(name = "amount_paise", nullable = false)
    private long amountPaise;

    @Column(name = "reason")
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RefundStatus status = RefundStatus.REQUESTED;

    @Enumerated(EnumType.STRING)
    @Column(name = "origin", nullable = false, updatable = false)
    private RefundOrigin origin = RefundOrigin.REQUEST;

    @Column(name = "requested_by", updatable = false)
    private Long requestedBy;

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "decision_note")
    private String decisionNote;

    @Column(name = "override_after_attempt", nullable = false)
    private boolean overrideAfterAttempt;

    @Column(name = "gateway_refund_id")
    private String gatewayRefundId;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt = Instant.now();

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    public void moveTo(RefundStatus next) {
        status.requireMoveTo(next);
        status = next;
    }
}
