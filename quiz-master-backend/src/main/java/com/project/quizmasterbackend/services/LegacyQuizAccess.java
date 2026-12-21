package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.support.QuizAccessPolicy;
import com.project.quizmasterbackend.support.QuizAccessPolicy.Access;
import com.project.quizmasterbackend.tenant.PlatformOrganisation;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Which quizzes the old /api/quiz, /api/question and /api/quizResult endpoints show and let the caller take. The rules are
 * the visibility rules of {@link QuizAccessPolicy}: the platform admin sees and manages every platform quiz; a logged-in user
 * sees PUBLISHED platform quizzes shared with all members (and free PUBLIC ones); a student also reaches the college quizzes
 * assigned to them by id (the list itself stays the platform catalogue; /api/me/exams lists the assigned ones). Another
 * college's quiz is a 404. Taking adds the exam window, the attempt limit and the exam-engine check ({@link QuizAccessService}).
 */
@Component
public class LegacyQuizAccess {

    private final PlatformOrganisation platform;
    private final QuizAccessService access;

    public LegacyQuizAccess(PlatformOrganisation platform, QuizAccessService access) {
        this.platform = platform;
        this.access = access;
    }

    public boolean isAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
    }

    public long platformId() {
        return platform.id();
    }

    public QuizAccessService service() {
        return access;
    }

    public boolean canSee(Quiz q) {
        return access.access(q) != Access.NONE;
    }

    /** What the caller may do with the quiz (NONE, PARTICIPANT or STAFF). */
    public Access accessOf(Quiz q) {
        return access.access(q);
    }

    /** The quiz itself when the caller may see it, else the same 404 as for a quiz that does not exist. */
    public Quiz require(Quiz q, Long id) {
        return access.requireView(q, id);
    }

    /** For changes through the old admin endpoints: only the platform admin, and only on platform quizzes. */
    public Quiz requireManageable(Quiz q, Long id) {
        if (q == null || q.getOwnerOrganisationId() != platform.id() || !isAdmin()) throw new NotFoundException("Quiz", id);
        return q;
    }

    /** A quiz the caller may start now, else the 404 / 409 explaining why not (staff are exempt from the window and attempt limit). */
    public Quiz requireTakeable(Quiz q, Long id, boolean submitting) {
        require(q, id);
        access.requireCanTake(q, access.access(q), submitting);
        return q;
    }

    /** In the exam window for a participant; staff always pass. Used to keep closed quizzes out of the old lists. */
    public boolean listable(Quiz q) {
        Access a = accessOf(q);
        if (a == Access.STAFF) return true;
        // The old lists keep hiding paid public quizzes (they are bought and taken through the public pages).
        if (q.getVisibility() == com.project.quizmasterbackend.models.QuizVisibility.PUBLIC && q.getPricePaise() > 0) return false;
        return QuizAccessPolicy.windowState(q, Instant.now()) == QuizAccessPolicy.WindowState.AVAILABLE;
    }
}
