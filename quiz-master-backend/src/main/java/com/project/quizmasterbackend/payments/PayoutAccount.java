package com.project.quizmasterbackend.payments;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A creator's connected payout account (Stripe Connect Express, or a simulated one in DEMO). */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "payout_account")
public class PayoutAccount {

    @Id
    @Column(name = "seller_user_id")
    private Long sellerUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "gateway", nullable = false)
    private GatewayType gateway;

    @Column(name = "stripe_account_id", nullable = false)
    private String stripeAccountId;

    @Column(name = "charges_enabled", nullable = false)
    private boolean chargesEnabled;

    @Column(name = "payouts_enabled", nullable = false)
    private boolean payoutsEnabled;

    @Column(name = "details_submitted", nullable = false)
    private boolean detailsSubmitted;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
