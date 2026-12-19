package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/**
 * The learning item state machine (the single place for its transition rules).
 * <pre>
 * DRAFT       -> IN_REVIEW (submit, public content), PUBLISHED (publish, content that needs no review), ARCHIVED
 * IN_REVIEW   -> PUBLISHED (admin approves), REJECTED (admin rejects, with a reason), DRAFT (author withdraws), ARCHIVED
 * PUBLISHED   -> UNPUBLISHED, ARCHIVED
 * REJECTED    -> DRAFT, ARCHIVED
 * UNPUBLISHED -> DRAFT, PUBLISHED, IN_REVIEW (public content is reviewed again), ARCHIVED
 * ARCHIVED    -> DRAFT (restore)
 * TAKEN_DOWN  -> the status it was taken down from (admin restore only)
 * </pre>
 * Any status except ARCHIVED and TAKEN_DOWN can be TAKEN_DOWN by the platform admin. Who may make each move is decided by the services:
 * the author (or a manager of the owning workspace) submits, publishes, unpublishes, archives and withdraws; only the platform admin
 * approves, rejects, takes down and restores.
 */
public enum LearningStatus {
    DRAFT, IN_REVIEW, PUBLISHED, REJECTED, UNPUBLISHED, ARCHIVED, TAKEN_DOWN;

    /** The moves the author side can make from here (take-down and restore are separate admin moves). */
    public Set<LearningStatus> allowedNext() {
        return switch (this) {
            case DRAFT -> EnumSet.of(IN_REVIEW, PUBLISHED, ARCHIVED);
            case IN_REVIEW -> EnumSet.of(PUBLISHED, REJECTED, DRAFT, ARCHIVED);
            case PUBLISHED -> EnumSet.of(UNPUBLISHED, ARCHIVED);
            case REJECTED -> EnumSet.of(DRAFT, ARCHIVED);
            case UNPUBLISHED -> EnumSet.of(DRAFT, PUBLISHED, IN_REVIEW, ARCHIVED);
            case ARCHIVED -> EnumSet.of(DRAFT);
            case TAKEN_DOWN -> EnumSet.noneOf(LearningStatus.class);
        };
    }

    public boolean canMoveTo(LearningStatus next) {
        return allowedNext().contains(next);
    }

    public void requireMoveTo(LearningStatus next) {
        if (!canMoveTo(next)) throw new ConflictException("Learning content cannot move from " + this + " to " + next);
    }

    /** The admin may take any item down except one that is already down or archived. */
    public boolean canBeTakenDown() {
        return this != TAKEN_DOWN && this != ARCHIVED;
    }

    /** The content can still be edited by its author in this status (a published one goes through review when it is public). */
    public boolean editable() {
        return this == DRAFT || this == REJECTED || this == UNPUBLISHED || this == PUBLISHED;
    }
}
