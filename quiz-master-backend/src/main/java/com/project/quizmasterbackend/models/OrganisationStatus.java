package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * Organisation state machine (the single place for its transition rules). All moves are made by the platform admin.
 * APPLIED -> ACTIVE (approve) | REJECTED (reject); ACTIVE -> SUSPENDED (suspend); SUSPENDED -> ACTIVE (reactivate).
 * An organisation created directly by the platform admin starts ACTIVE.
 */
public enum OrganisationStatus {
    APPLIED, ACTIVE, REJECTED, SUSPENDED;

    public Set<OrganisationStatus> allowedNext() {
        return switch (this) {
            case APPLIED -> EnumSet.of(ACTIVE, REJECTED);
            case ACTIVE -> EnumSet.of(SUSPENDED);
            case SUSPENDED -> EnumSet.of(ACTIVE);
            case REJECTED -> EnumSet.noneOf(OrganisationStatus.class);
        };
    }

    public boolean canMoveTo(OrganisationStatus next) {
        return allowedNext().contains(next);
    }

    /** Illegal transitions are reported as 409 CONFLICT. */
    public void requireMoveTo(OrganisationStatus next) {
        if (!canMoveTo(next)) {
            throw new ConflictException("Organisation cannot move from " + this + " to " + next);
        }
    }
}
