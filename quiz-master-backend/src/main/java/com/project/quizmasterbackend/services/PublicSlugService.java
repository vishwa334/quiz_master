package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizSlugHistory;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.QuizSlugHistoryRepository;
import com.project.quizmasterbackend.support.CreatorSlugs;
import com.project.quizmasterbackend.support.QuizSlugs;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

/**
 * The public link of a quiz ({@code /quiz/{slug}}): created when the quiz becomes PUBLIC and PUBLISHED (the quiz's own slug,
 * "-2", "-3"... on a clash), kept after unpublishing so shared links stay reserved, and changeable by the owner once every
 * 30 days (whole UTC days, the same rule as creator links). An old link goes to quiz_slug_history, redirects to the new
 * one and can never be taken by another quiz. Runs inside the caller's transaction.
 */
@Service
public class PublicSlugService {

    private final QuizRepository quizzes;
    private final QuizSlugHistoryRepository history;
    private final AuditService audit;

    public PublicSlugService(QuizRepository quizzes, QuizSlugHistoryRepository history, AuditService audit) {
        this.quizzes = quizzes;
        this.history = history;
        this.audit = audit;
    }

    /** Gives the quiz a public link when it has none yet (never changes an existing one). */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void ensure(Quiz quiz) {
        if (quiz.getPublicSlug() != null) return;
        quiz.setPublicSlug(QuizSlugs.unique(quiz.getSlug(), s -> takenByAnother(s, quiz.getQuizId())));
    }

    /** Null when the (normalised) link is free for this quiz ("own" = the quiz being edited, if any). */
    @Transactional(readOnly = true)
    public QuizSlugs.Problem problem(String slug, Quiz own) {
        if (!QuizSlugs.valid(slug)) return QuizSlugs.Problem.INVALID;
        if (own != null && slug.equals(own.getPublicSlug())) return QuizSlugs.Problem.CURRENT;
        return takenByAnother(slug, own == null ? null : own.getQuizId()) ? QuizSlugs.Problem.TAKEN : null;
    }

    /**
     * Sets or changes the public link. The first link of a quiz that has none is not a change. Changing an existing link
     * is allowed when it was never changed or 30 whole UTC days after the last change (else 409 SLUG_CHANGE_TOO_SOON with
     * data.nextChangeAt). The old link is kept so it redirects.
     */
    @Transactional
    public void change(Quiz quiz, String requested, Long actorUserId, long organisationId) {
        String slug = QuizSlugs.normalise(requested);
        QuizSlugs.Problem p = problem(slug, quiz);
        if (p == QuizSlugs.Problem.TAKEN) throw new ApiException(HttpStatus.CONFLICT, "SLUG_TAKEN", p.message());
        if (p != null) throw new FieldValidationException("slug", p.message());
        String old = quiz.getPublicSlug();
        if (old != null) {
            LocalDate today = LocalDate.now(ZoneOffset.UTC);
            if (!CreatorSlugs.canChange(quiz.getPublicSlugChangedAt(), today)) {
                LocalDate next = CreatorSlugs.nextChangeDate(quiz.getPublicSlugChangedAt());
                throw new ApiException(HttpStatus.CONFLICT, "SLUG_CHANGE_TOO_SOON",
                        "The public link can be changed once every " + CreatorSlugs.CHANGE_INTERVAL_DAYS + " days; next change on " + next,
                        Map.of("nextChangeAt", next.toString()));
            }
            history.deleteById(slug); // taking back one of the quiz's own old links: it is live again, not a redirect
            history.flush();
            QuizSlugHistory h = new QuizSlugHistory();
            h.setOldSlug(old);
            h.setQuizId(quiz.getQuizId());
            history.save(h);
            quiz.setPublicSlugChangedAt(Instant.now());
        }
        quiz.setPublicSlug(slug);
        audit.record(actorUserId, organisationId, AuditAction.QUIZ_PUBLIC_SLUG_CHANGED, "QUIZ", quiz.getQuizId(),
                "from=" + old + " to=" + slug);
    }

    /** The quiz an old public link used to belong to. */
    @Transactional(readOnly = true)
    public Optional<Long> quizOfOldSlug(String slug) {
        return history.findById(slug).map(QuizSlugHistory::getQuizId);
    }

    private boolean takenByAnother(String slug, Long ownQuizId) {
        boolean live = ownQuizId == null ? quizzes.existsByPublicSlug(slug) : quizzes.existsByPublicSlugAndQuizIdNot(slug, ownQuizId);
        if (live) return true;
        Optional<QuizSlugHistory> old = history.findById(slug);
        return old.isPresent() && !old.get().getQuizId().equals(ownQuizId);
    }
}
