package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * Membership state machine (the single place for its transition rules).
 * PENDING -> ACTIVE (approve) | REJECTED (reject), by the college admin (or the platform admin through organisation
 * approval for the applicant); ACTIVE <-> SUSPENDED by the college admin. A membership created by the college admin
 * starts ACTIVE; one created by self-registration with a join code starts PENDING.
 */
public enum MembershipStatus {
    PENDING, ACTIVE, REJECTED, SUSPENDED;

    public Set<MembershipStatus> allowedNext() {
        return switch (this) {
            case PENDING -> EnumSet.of(ACTIVE, REJECTED);
            case ACTIVE -> EnumSet.of(SUSPENDED);
            case SUSPENDED -> EnumSet.of(ACTIVE);
            case REJECTED -> EnumSet.noneOf(MembershipStatus.class);
        };
    }

    public boolean canMoveTo(MembershipStatus next) {
        return allowedNext().contains(next);
    }

    /** Illegal transitions are reported as 409 CONFLICT. */
    public void requireMoveTo(MembershipStatus next) {
        if (!canMoveTo(next)) {
            throw new ConflictException("Membership cannot move from " + this + " to " + next, "INVALID_TRANSITION");
        }
    }
}
