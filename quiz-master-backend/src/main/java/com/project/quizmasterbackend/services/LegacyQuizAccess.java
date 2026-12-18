package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.tenant.PlatformOrganisation;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Which quizzes the old /api/quiz, /api/question and /api/quizResult endpoints show to the caller. The platform admin
 * sees and manages every platform quiz; any other logged-in user sees the PUBLISHED platform quizzes. College and creator
 * quizzes never appear here (they use the new endpoints). Piece 6c extends this (visibility matrix, exam window).
 */
@Component
public class LegacyQuizAccess {

    private final PlatformOrganisation platform;

    public LegacyQuizAccess(PlatformOrganisation platform) {
        this.platform = platform;
    }

    public boolean isAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
    }

    public long platformId() {
        return platform.id();
    }

    public boolean canSee(Quiz q) {
        if (q.getOwnerOrganisationId() != platform.id()) return false;
        if (isAdmin()) return true;
        return q.getStatus() == QuizStatus.PUBLISHED
                && (q.getVisibility() == QuizVisibility.PLATFORM_MEMBERS || q.getVisibility() == QuizVisibility.PUBLIC);
    }

    /** The quiz itself when the caller may see it, else the same 404 as for a quiz that does not exist. */
    public Quiz require(Quiz q, Long id) {
        if (q == null || !canSee(q)) throw new NotFoundException("Quiz", id);
        return q;
    }
}
