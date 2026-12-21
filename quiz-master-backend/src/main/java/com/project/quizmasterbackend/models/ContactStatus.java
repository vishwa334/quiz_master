package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * Contact message state machine. A new message is NEW; the platform admin marks it READ and then ARCHIVED.
 * <pre>
 * NEW      -> READ | ARCHIVED
 * READ     -> NEW (mark unread) | ARCHIVED
 * ARCHIVED -> READ (restore)
 * </pre>
 * Who moves it: the platform admin only (the public form only creates NEW messages). Illegal moves are 409.
 */
public enum ContactStatus {
    NEW, READ, ARCHIVED;

    public Set<ContactStatus> allowedNext() {
        return switch (this) {
            case NEW -> EnumSet.of(READ, ARCHIVED);
            case READ -> EnumSet.of(NEW, ARCHIVED);
            case ARCHIVED -> EnumSet.of(READ);
        };
    }

    public boolean canMoveTo(ContactStatus next) {
        return allowedNext().contains(next);
    }

    public void requireMoveTo(ContactStatus next) {
        if (!canMoveTo(next)) throw new ConflictException("A " + this + " message cannot move to " + next);
    }
}
