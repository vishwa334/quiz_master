package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * A creator's earning of one sale. HELD: the creator had no ready payout account (money waits on the platform). PENDING: sold through a
 * destination charge, waiting for the gateway's transfer. AVAILABLE: reserved for later payout rules. PAID_OUT: transferred. REVERSED:
 * the sale was refunded in full.
 */
public enum EarningStatus {
    HELD, PENDING, AVAILABLE, PAID_OUT, REVERSED;

    public Set<EarningStatus> allowedNext() {
        return switch (this) {
            case HELD -> EnumSet.of(PENDING, PAID_OUT, REVERSED);
            case PENDING -> EnumSet.of(AVAILABLE, PAID_OUT, REVERSED);
            case AVAILABLE -> EnumSet.of(PAID_OUT, REVERSED);
            case PAID_OUT -> EnumSet.of(REVERSED);
            case REVERSED -> EnumSet.noneOf(EarningStatus.class);
        };
    }

    public boolean canMoveTo(EarningStatus next) {
        return allowedNext().contains(next);
    }

    public void requireMoveTo(EarningStatus next) {
        if (!canMoveTo(next)) throw new ConflictException("Earning cannot move from " + this + " to " + next);
    }
}
