package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/** Refund state machine: REQUESTED to APPROVED to PROCESSED or FAILED; REQUESTED to REJECTED. Only an admin moves it. */
public enum RefundStatus {
    REQUESTED, APPROVED, PROCESSED, FAILED, REJECTED;

    public Set<RefundStatus> allowedNext() {
        return switch (this) {
            case REQUESTED -> EnumSet.of(APPROVED, REJECTED);
            case APPROVED -> EnumSet.of(PROCESSED, FAILED);
            case PROCESSED, FAILED, REJECTED -> EnumSet.noneOf(RefundStatus.class);
        };
    }

    public boolean canMoveTo(RefundStatus next) {
        return allowedNext().contains(next);
    }

    public void requireMoveTo(RefundStatus next) {
        if (!canMoveTo(next)) throw new ConflictException("Refund cannot move from " + this + " to " + next);
    }
}
