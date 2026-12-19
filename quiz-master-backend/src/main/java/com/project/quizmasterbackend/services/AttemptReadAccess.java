package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.services.AttemptStaffScope.Scope;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * Who may read the result of an attempt (card, PDF). The student: their own, only once PUBLISHED. Staff: attempts inside their
 * scope (college admin: the college; teacher: students of their departments; creator: their workspace; platform admin: platform
 * quizzes) once EVALUATED, published or not. Everything else is a 404, so another student's, another college's or an unknown
 * attempt look the same. A student's own unpublished attempt is a 409 (nothing about the result is revealed).
 */
@Component
public class AttemptReadAccess {

    /** The attempt and how it was reached: own = the student themselves, otherwise staff within the scope. */
    public record Granted(QuizAttempt attempt, boolean own) {
        public boolean published() {
            return attempt.getStatus() == AttemptStatus.PUBLISHED;
        }
    }

    private final QuizAttemptRepository attempts;
    private final AttemptStaffScope scopes;
    private final TenantLookup lookup;

    public AttemptReadAccess(QuizAttemptRepository attempts, AttemptStaffScope scopes, TenantLookup lookup) {
        this.attempts = attempts;
        this.scopes = scopes;
        this.lookup = lookup;
    }

    public Granted resolve(long attemptId) {
        long me = lookup.context().userId();
        QuizAttempt a = attempts.findById(attemptId).orElse(null);
        if (a == null) throw new NotFoundException("Attempt", attemptId);
        if (a.getUserId() == me && a.getStatus() == AttemptStatus.PUBLISHED) return new Granted(a, true);
        Scope scope = staffScope();
        boolean staff = scope != null && attempts.findBy(visibleById(scope, attemptId), q -> q.exists());
        if (staff) {
            if (a.getStatus() != AttemptStatus.EVALUATED && a.getStatus() != AttemptStatus.PUBLISHED) {
                throw new ApiException(HttpStatus.CONFLICT, "RESULT_NOT_READY", "This attempt has not been evaluated yet.");
            }
            return new Granted(a, false);
        }
        if (a.getUserId() == me) {
            throw new ApiException(HttpStatus.CONFLICT, "RESULT_NOT_PUBLISHED", "Your result has not been published yet.");
        }
        throw new NotFoundException("Attempt", attemptId);
    }

    /** The staff scope of the caller, or null when they are not staff of an organisation (a student or a person with no college). */
    public Scope staffScope() {
        try {
            return scopes.current();
        } catch (AccessDeniedException e) {
            return null;
        }
    }

    public Specification<QuizAttempt> visibleById(Scope scope, long attemptId) {
        return Specification.<QuizAttempt>where(scopes.visible(scope)).and((root, query, cb) -> cb.equal(root.get("id"), attemptId));
    }
}
