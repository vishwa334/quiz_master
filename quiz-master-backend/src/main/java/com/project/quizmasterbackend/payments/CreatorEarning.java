package com.project.quizmasterbackend.payments;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A creator's share of one paid sale. net = what the creator earns at the time of sale; refunded = the part taken back by refunds. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "creator_earning")
public class CreatorEarning {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_id", nullable = false, updatable = false)
    private Long paymentId;

    @Column(name = "seller_user_id", nullable = false, updatable = false)
    private Long sellerUserId;

    @Column(name = "gross_paise", nullable = false, updatable = false)
    private long grossPaise;

    @Column(name = "commission_paise", nullable = false, updatable = false)
    private long commissionPaise;

    @Column(name = "net_paise", nullable = false, updatable = false)
    private long netPaise;

    @Column(name = "refunded_paise", nullable = false)
    private long refundedPaise;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private EarningStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public void moveTo(EarningStatus next) {
        if (next == status) return;
        status.requireMoveTo(next);
        status = next;
        updatedAt = Instant.now();
    }
}
