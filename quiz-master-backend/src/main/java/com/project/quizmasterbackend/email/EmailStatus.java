package com.project.quizmasterbackend.email;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * Outbox state machine (the single place for its transition rules).
 * <pre>
 * QUEUED   -> SENDING (dispatcher claim) | CANCELLED (admin)
 * SENDING  -> SENT | RETRYING | FAILED (dispatcher result; RETRYING also by crash recovery)
 * RETRYING -> SENDING (dispatcher claim) | FAILED (5th attempt, by dispatcher) | CANCELLED (admin)
 * FAILED   -> QUEUED (admin Retry, attempts reset) | CANCELLED (admin)
 * SENT, CANCELLED, SKIPPED_PREFERENCE are final.
 * SKIPPED_PREFERENCE: the recipient switched this (non-critical) notification off; the row is kept in the log and never sent.
 * </pre>
 * Who moves it: the dispatcher job (claim and result) and the platform admin (retry, cancel). Illegal moves are 409.
 */
public enum EmailStatus {
    QUEUED, SENDING, RETRYING, SENT, FAILED, CANCELLED, SKIPPED_PREFERENCE;

    public Set<EmailStatus> allowedNext() {
        return switch (this) {
            case QUEUED -> EnumSet.of(SENDING, CANCELLED);
            case SENDING -> EnumSet.of(SENT, RETRYING, FAILED);
            case RETRYING -> EnumSet.of(SENDING, FAILED, CANCELLED);
            case FAILED -> EnumSet.of(QUEUED, CANCELLED);
            case SENT, CANCELLED, SKIPPED_PREFERENCE -> EnumSet.noneOf(EmailStatus.class);
        };
    }

    public boolean canMoveTo(EmailStatus next) {
        return allowedNext().contains(next);
    }

    /** Illegal transitions are reported as 409 CONFLICT. */
    public void requireMoveTo(EmailStatus next) {
        if (!canMoveTo(next)) {
            throw new ConflictException("Email cannot move from " + this + " to " + next);
        }
    }
}
