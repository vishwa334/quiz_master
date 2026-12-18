package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * Membership state machine (the single place for its transition rules).
 * PENDING -> ACTIVE (approve) | REJECTED (reject), by the college admin (or the platform admin through organisation
 * approval for the applicant); ACTIVE <-> SUSPENDED by the college admin. PENDING, ACTIVE and SUSPENDED -> REMOVED
 * (remove from college, by the college admin) is terminal: the only way back is adding the same person with the same
 * role again, which reuses the row (REMOVED -> ACTIVE, see {@link #requireReAdd()}). A membership created by the college admin
 * starts ACTIVE; one created by self-registration with a join code starts PENDING.
 */
public enum MembershipStatus {
    PENDING, ACTIVE, REJECTED, SUSPENDED, REMOVED;

    public Set<MembershipStatus> allowedNext() {
        return switch (this) {
            case PENDING -> EnumSet.of(ACTIVE, REJECTED, REMOVED);
            case ACTIVE -> EnumSet.of(SUSPENDED, REMOVED);
            case SUSPENDED -> EnumSet.of(ACTIVE, REMOVED);
            case REJECTED, REMOVED -> EnumSet.noneOf(MembershipStatus.class);
        };
    }

    public boolean canMoveTo(MembershipStatus next) {
        return allowedNext().contains(next);
    }

    /** The one extra edge: a REMOVED membership becomes ACTIVE again only when the college admin adds the person again. */
    public void requireReAdd() {
        if (this != REMOVED) {
            throw new ConflictException("Membership cannot move from " + this + " to ACTIVE this way", "INVALID_TRANSITION");
        }
    }

    /** Illegal transitions are reported as 409 CONFLICT. */
    public void requireMoveTo(MembershipStatus next) {
        if (!canMoveTo(next)) {
            throw new ConflictException("Membership cannot move from " + this + " to " + next, "INVALID_TRANSITION");
        }
    }
}
