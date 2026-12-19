package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.payments.PaymentRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.QuizAssignmentRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.support.QuizAccessPolicy;
import com.project.quizmasterbackend.support.QuizAccessPolicy.Access;
import com.project.quizmasterbackend.tenant.PlatformOrganisation;
import com.project.quizmasterbackend.tenant.QuizViewer;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantHolder;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import com.project.quizmasterbackend.models.User;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who may see and take a quiz, with the database lookups the pure {@link QuizAccessPolicy} needs (assignments, attempts,
 * question types). The legacy exam endpoints and the student exam list use it, so the visibility rules live in one place.
 * Call inside a transaction.
 */
@Service
public class QuizAccessService {

    private final PlatformOrganisation platform;
    private final QuizAssignmentRepository assignments;
    private final QuizAttemptRepository attempts;
    private final QuizQuestionRepository links;
    private final OrganisationRepository organisations;
    private final EmailVerificationService verification;
    private final PaymentRepository payments;

    public QuizAccessService(PlatformOrganisation platform, QuizAssignmentRepository assignments, QuizAttemptRepository attempts,
                             QuizQuestionRepository links, OrganisationRepository organisations, EmailVerificationService verification,
                             PaymentRepository payments) {
        this.verification = verification;
        this.payments = payments;
        this.organisations = organisations;
        this.platform = platform;
        this.assignments = assignments;
        this.attempts = attempts;
        this.links = links;
    }

    /** The caller as a viewer, or null for an anonymous visitor. */
    public QuizViewer viewer() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) return null;
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
        TenantContext ctx = TenantHolder.get();
        long userId = auth.getPrincipal() instanceof User u ? u.getUserId() : ctx == null ? 0 : ctx.userId();
        if (ctx == null) return new QuizViewer(userId, admin, null, Set.<MembershipRole>of(), Set.of());
        Set<MembershipRole> roles = ctx.roles().isEmpty() ? Set.of() : EnumSet.copyOf(ctx.roles());
        return new QuizViewer(userId, admin, ctx.organisationId(), roles, ctx.studentDepartmentIds());
    }

    public Access access(Quiz quiz) {
        return access(quiz, viewer());
    }

    public Access access(Quiz quiz, QuizViewer viewer) {
        Access decided = QuizAccessPolicy.decide(quiz, viewer, platform.id(), () -> isAssigned(quiz.getQuizId(), viewer));
        // A suspended owner's public quizzes disappear for everyone but its own staff, like a quiz that does not exist.
        if (decided == Access.PARTICIPANT && quiz.getVisibility() == QuizVisibility.PUBLIC
                && quiz.getOwnerOrganisationId() != platform.id() && !ownerActive(quiz.getOwnerOrganisationId())) {
            return Access.NONE;
        }
        return decided;
    }

    private boolean ownerActive(long organisationId) {
        return organisations.findById(organisationId).map(o -> o.getStatus() == OrganisationStatus.ACTIVE).orElse(false);
    }

    public boolean isAssigned(long quizId, QuizViewer viewer) {
        if (viewer == null) return false;
        Collection<Long> depts = viewer.studentDepartmentIds().isEmpty() ? List.of(-1L) : viewer.studentDepartmentIds();
        return assignments.isAssigned(quizId, viewer.userId(), depts);
    }

    /** The quiz when the caller may see it, else the same 404 as for a quiz that does not exist. */
    public Quiz requireView(Quiz quiz, Long id) {
        if (quiz == null || access(quiz) == Access.NONE) throw new NotFoundException("Quiz", id);
        return quiz;
    }

    // ---------------------------------------------------------------- taking a quiz

    /**
     * Start/submit checks for a participant: a paid public quiz the person has not bought (409 PAYMENT_REQUIRED; a PAID or PARTIALLY_REFUNDED payment unlocks it, a full refund locks it again), the exam window (409 EXAM_NOT_OPEN / EXAM_CLOSED), the attempt limit
     * (409 ATTEMPTS_EXHAUSTED) and, for the old exam page only, whether it can show every question (409 REQUIRES_EXAM_ENGINE).
     * Staff previewing their own quiz are exempt. A submit is accepted until the window end plus the quiz duration,
     * because a student who started at the last minute still gets their time.
     * The 3-argument form is the old exam page's rule (with the engine check); the exam engine itself calls the 4-argument form with legacyPage = false.
     */
    public void requireCanTake(Quiz quiz, Access access, boolean submitting) {
        requireCanTake(quiz, access, submitting, true);
    }

    /** @param legacyPage true: the old exam page (one answer of four options, results shown at once), so a quiz it cannot show or that holds results is 409 REQUIRES_EXAM_ENGINE */
    public void requireCanTake(Quiz quiz, Access access, boolean submitting, boolean legacyPage) {
        if (access == Access.STAFF) return;
        if (quiz.getVisibility() == QuizVisibility.PUBLIC && quiz.getPricePaise() > 0 && !purchased(quiz)) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_REQUIRED", "This quiz is paid. Buy it to start.",
                    Map.of("pricePaise", String.valueOf(quiz.getPricePaise()), "currency", quiz.getCurrency()));
        }
        Instant now = Instant.now();
        QuizAccessPolicy.WindowState state = QuizAccessPolicy.windowState(quiz, now);
        if (state == QuizAccessPolicy.WindowState.UPCOMING) {
            throw new ApiException(HttpStatus.CONFLICT, "EXAM_NOT_OPEN", "This exam has not opened yet.",
                    Map.of("startsAt", quiz.getStartsAt().toString()));
        }
        if (state == QuizAccessPolicy.WindowState.CLOSED && !(submitting && withinSubmitGrace(quiz, now))) {
            throw new ApiException(HttpStatus.CONFLICT, "EXAM_CLOSED", "This exam is closed.", Map.of("endsAt", quiz.getEndsAt().toString()));
        }
        if (quiz.getMaxAttempts() != null) {
            long used = attemptsUsed(quiz.getQuizId());
            if (used >= quiz.getMaxAttempts()) {
                throw new ApiException(HttpStatus.CONFLICT, "ATTEMPTS_EXHAUSTED", "You have used all attempts for this exam.",
                        Map.of("maxAttempts", String.valueOf(quiz.getMaxAttempts()), "attemptsUsed", String.valueOf(used)));
            }
        }
        if (legacyPage && (quiz.isHoldResults() || !links.quizIdsNeedingEngine(List.of(quiz.getQuizId())).isEmpty())) {
            throw new ApiException(HttpStatus.CONFLICT, "REQUIRES_EXAM_ENGINE", "This quiz opens with the new exam engine.");
        }
    }

    /**
     * Where a participant starts a NEW attempt: 409 EMAIL_NOT_VERIFIED when the platform setting requireVerifiedEmailToAttempt is on and
     * the person's address is not confirmed (off by default). Staff and anonymous callers are not checked; resuming a running attempt is
     * never blocked (callers skip this check then).
     */
    public void requireVerifiedToStart(Access access) {
        if (access == Access.STAFF) return;
        QuizViewer v = viewer();
        if (v != null) verification.requireVerifiedToStart(v.userId());
    }

    /** Same checks without throwing: true when a participant can start the quiz now (lists of questions use it to hide closed quizzes). */
    public boolean canTake(Quiz quiz, Access access) {
        try {
            requireCanTake(quiz, access, false);
            return true;
        } catch (ApiException e) {
            return false;
        }
    }

    /** True when the signed-in person owns the quiz: a payment of theirs for it is PAID or PARTIALLY_REFUNDED. */
    private boolean purchased(Quiz quiz) {
        QuizViewer v = viewer();
        return v != null && v.userId() > 0 && payments.hasEntitlement(v.userId(), quiz.getQuizId());
    }

    private static boolean withinSubmitGrace(Quiz quiz, Instant now) {
        int minutes = quiz.getDurationMinutes() == null ? 0 : quiz.getDurationMinutes();
        return !now.isAfter(quiz.getEndsAt().plus(Duration.ofMinutes(minutes)));
    }

    public long attemptsUsed(long quizId) {
        QuizViewer v = viewer();
        return v == null ? 0 : attempts.countByQuizIdAndUserId(quizId, v.userId());
    }
}
