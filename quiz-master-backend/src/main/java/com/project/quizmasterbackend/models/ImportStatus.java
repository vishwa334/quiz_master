package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * Member import state machine (the single place for its transition rules).
 * PREVIEWED -> IMPORTED (commit) | CANCELLED (cancel) | EXPIRED (scheduler, 24 h after upload). The other states are final.
 * Illegal moves are 409.
 */
public enum ImportStatus {
    PREVIEWED, IMPORTED, CANCELLED, EXPIRED;

    public Set<ImportStatus> allowedNext() {
        return this == PREVIEWED ? EnumSet.of(IMPORTED, CANCELLED, EXPIRED) : EnumSet.noneOf(ImportStatus.class);
    }

    public boolean canMoveTo(ImportStatus next) {
        return allowedNext().contains(next);
    }

    public void requireMoveTo(ImportStatus next) {
        if (!canMoveTo(next)) {
            throw new ConflictException("Import cannot move from " + this + " to " + next);
        }
    }
}
