package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * Attempt state machine (the single place for its transition rules). Moves only go forward:
 * <ul>
 * <li>IN_PROGRESS to SUBMITTED: the student submits, or the time is up (the server does it for them).</li>
 * <li>SUBMITTED to EVALUATED: nothing is left to mark by hand (at once for objective answers, otherwise after the evaluator
 * has marked every written answer).</li>
 * <li>EVALUATED to PUBLISHED: the quiz owner's staff publish the result, or it is published at once when the quiz does not hold results.</li>
 * </ul>
 * Staff marking a written answer changes marks inside SUBMITTED / EVALUATED but is not a transition; a PUBLISHED attempt is final.
 */
public enum AttemptStatus {
    IN_PROGRESS, SUBMITTED, EVALUATED, PUBLISHED;

    public Set<AttemptStatus> allowedNext() {
        return switch (this) {
            case IN_PROGRESS -> EnumSet.of(SUBMITTED);
            case SUBMITTED -> EnumSet.of(EVALUATED);
            case EVALUATED -> EnumSet.of(PUBLISHED);
            case PUBLISHED -> EnumSet.noneOf(AttemptStatus.class);
        };
    }

    public boolean canMoveTo(AttemptStatus next) {
        return allowedNext().contains(next);
    }

    public void requireMoveTo(AttemptStatus next) {
        if (!canMoveTo(next)) throw new ConflictException("Attempt cannot move from " + this + " to " + next);
    }
}
