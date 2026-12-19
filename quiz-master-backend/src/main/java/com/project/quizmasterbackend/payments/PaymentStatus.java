package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * Payment state machine (the single place for its transition rules).
 * <ul>
 * <li>CREATED to PENDING: the gateway session exists and the buyer is paying; CREATED or PENDING to CANCELLED / FAILED.</li>
 * <li>PENDING to PAID: the gateway confirmed the money. Because webhook events can arrive out of order, a payment that was marked
 * FAILED or CANCELLED can still become PAID when the gateway later says the session was paid (a card retry on the same checkout page).</li>
 * <li>PAID to PARTIALLY_REFUNDED or REFUNDED; PARTIALLY_REFUNDED to more refunds and finally REFUNDED.</li>
 * </ul>
 * PAID, PARTIALLY_REFUNDED are the states that entitle the buyer to take the quiz; REFUNDED revokes it.
 */
public enum PaymentStatus {
    CREATED, PENDING, PAID, FAILED, CANCELLED, PARTIALLY_REFUNDED, REFUNDED;

    public Set<PaymentStatus> allowedNext() {
        return switch (this) {
            case CREATED -> EnumSet.of(PENDING, PAID, FAILED, CANCELLED);
            case PENDING -> EnumSet.of(PAID, FAILED, CANCELLED);
            case FAILED, CANCELLED -> EnumSet.of(PAID);
            case PAID -> EnumSet.of(PARTIALLY_REFUNDED, REFUNDED);
            case PARTIALLY_REFUNDED -> EnumSet.of(PARTIALLY_REFUNDED, REFUNDED);
            case REFUNDED -> EnumSet.noneOf(PaymentStatus.class);
        };
    }

    public boolean canMoveTo(PaymentStatus next) {
        return allowedNext().contains(next);
    }

    public void requireMoveTo(PaymentStatus next) {
        if (!canMoveTo(next)) throw new ConflictException("Payment cannot move from " + this + " to " + next);
    }

    /** The buyer may take the quiz. */
    public boolean entitles() {
        return this == PAID || this == PARTIALLY_REFUNDED;
    }

    /** Still waiting for the buyer (an open checkout that is reused). */
    public boolean open() {
        return this == CREATED || this == PENDING;
    }

    /** Money was received at some point (a receipt exists). */
    public boolean received() {
        return this == PAID || this == PARTIALLY_REFUNDED || this == REFUNDED;
    }

    public static final Set<PaymentStatus> ENTITLING = EnumSet.of(PAID, PARTIALLY_REFUNDED);
    public static final Set<PaymentStatus> RECEIVED = EnumSet.of(PAID, PARTIALLY_REFUNDED, REFUNDED);
}
