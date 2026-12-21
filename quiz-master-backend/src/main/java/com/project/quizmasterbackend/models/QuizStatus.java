package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * Quiz state machine (the single place for its transition rules; the endpoints that move it arrive in piece 6c).
 * DRAFT -> PUBLISHED -> ARCHIVED; PUBLISHED -> DRAFT (unpublish, only when no attempts exist); ARCHIVED -> DRAFT (restore).
 */
public enum QuizStatus {
    DRAFT, PUBLISHED, ARCHIVED;

    public Set<QuizStatus> allowedNext() {
        return switch (this) {
            case DRAFT -> EnumSet.of(PUBLISHED, ARCHIVED);
            case PUBLISHED -> EnumSet.of(DRAFT, ARCHIVED);
            case ARCHIVED -> EnumSet.of(DRAFT);
        };
    }

    public boolean canMoveTo(QuizStatus next) {
        return allowedNext().contains(next);
    }

    public void requireMoveTo(QuizStatus next) {
        if (!canMoveTo(next)) throw new ConflictException("Quiz cannot move from " + this + " to " + next);
    }
}
