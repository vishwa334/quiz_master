package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.tenant.QuizViewer;

import java.time.Instant;
import java.util.function.BooleanSupplier;

/**
 * The visibility rules of a quiz in one place (pure, no database). The answer is how the viewer relates to the quiz:
 * STAFF (owner organisation's staff, or the platform admin for platform quizzes: sees it in any state), PARTICIPANT
 * (may take it, once it is PUBLISHED and inside its window), or NONE (reported as 404, like a quiz that does not exist).
 * <ul>
 * <li>PUBLIC: anyone who is signed in may take a free one without any assignment; a paid one is seen but cannot be started
 * until the purchase flow of Phase 11 (409 PAYMENT_REQUIRED, see QuizAccessService.requireCanTake).</li>
 * <li>PLATFORM_MEMBERS: any logged-in user, platform quizzes only.</li>
 * <li>ORGANISATION: students of the owning college the quiz is assigned to (directly or through their department).</li>
 * <li>PRIVATE: staff of the owning organisation only.</li>
 * </ul>
 */
public final class QuizAccessPolicy {

    public enum Access {
        NONE, PARTICIPANT, STAFF
    }

    private QuizAccessPolicy() {
    }

    /**
     * @param assigned asks whether the quiz is assigned to the viewer (only called for ORGANISATION quizzes of a student of that college)
     */
    public static Access decide(Quiz quiz, QuizViewer viewer, long platformOrganisationId, BooleanSupplier assigned) {
        if (viewer != null) {
            if (viewer.isStaffOf(quiz.getOwnerOrganisationId())) return Access.STAFF;
            if (viewer.platformAdmin() && quiz.getOwnerOrganisationId() == platformOrganisationId) return Access.STAFF;
        }
        if (quiz.getStatus() != QuizStatus.PUBLISHED) return Access.NONE;
        return switch (quiz.getVisibility()) {
            case PUBLIC -> Access.PARTICIPANT;
            case PLATFORM_MEMBERS -> viewer != null && quiz.getOwnerOrganisationId() == platformOrganisationId ? Access.PARTICIPANT : Access.NONE;
            case ORGANISATION -> viewer != null && viewer.isStudentOf(quiz.getOwnerOrganisationId()) && assigned.getAsBoolean()
                    ? Access.PARTICIPANT : Access.NONE;
            case PRIVATE -> Access.NONE;
        };
    }

    // ---------------------------------------------------------------- exam window

    public enum WindowState {
        UPCOMING, AVAILABLE, CLOSED
    }

    /** UPCOMING before starts_at, CLOSED after ends_at, otherwise AVAILABLE (no window = always AVAILABLE). Both ends are inclusive. */
    public static WindowState windowState(Quiz quiz, Instant now) {
        if (quiz.getStartsAt() != null && now.isBefore(quiz.getStartsAt())) return WindowState.UPCOMING;
        if (quiz.getEndsAt() != null && now.isAfter(quiz.getEndsAt())) return WindowState.CLOSED;
        return WindowState.AVAILABLE;
    }
}
