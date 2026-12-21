package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.QuizView;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.payments.PublishPayoutGuard;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizQuestion;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizResultRepository;
import com.project.quizmasterbackend.support.QuizPublishChecks;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The quiz state machine's endpoints: publish, unpublish, archive, restore. Every move goes through
 * {@link QuizStatus} (illegal moves are 409), is limited to the quiz's author or an admin of the owning organisation
 * (another organisation's quiz is a 404), keeps the legacy is_active flag in step, and writes an audit row.
 * Publishing runs every check of {@link QuizPublishChecks} and answers 422 QUIZ_NOT_PUBLISHABLE with all failures.
 */
@Service
public class QuizLifecycleService {

    private final QuizManagementService management;
    private final QuizRepository quizzes;
    private final QuizQuestionRepository links;
    private final QuestionRepository questions;
    private final QuizResultRepository results;
    private final QuizAttemptRepository attempts;
    private final QuizAssignmentService assignments;
    private final AuditService audit;
    private final QuizActors actors;
    private final CatalogViews views;
    private final PublicQuizEvents publicEvents;
    private final ExamNotifications examNotifications;
    private final PublishPayoutGuard payoutGuard;

    public QuizLifecycleService(QuizManagementService management, QuizRepository quizzes, QuizQuestionRepository links,
                                QuestionRepository questions, QuizResultRepository results, QuizAttemptRepository attempts, QuizAssignmentService assignments,
                                AuditService audit, QuizActors actors, CatalogViews views, PublicQuizEvents publicEvents,
                                ExamNotifications examNotifications, PublishPayoutGuard payoutGuard) {
        this.payoutGuard = payoutGuard;
        this.examNotifications = examNotifications;
        this.publicEvents = publicEvents;
        this.management = management;
        this.quizzes = quizzes;
        this.links = links;
        this.questions = questions;
        this.results = results;
        this.attempts = attempts;
        this.assignments = assignments;
        this.audit = audit;
        this.actors = actors;
        this.views = views;
    }

    /** DRAFT to PUBLISHED, when every publish check passes. */
    @Transactional
    public QuizView publish(long id) {
        QuizActor actor = actors.current();
        Quiz quiz = editable(actor, id);
        if (quiz.getStatus() != QuizStatus.DRAFT) throw illegal(quiz.getStatus(), QuizStatus.PUBLISHED);
        Map<String, String> failures = QuizPublishChecks.failures(quiz, actor.kind(), facts(actor, quiz), Instant.now());
        if (!failures.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "QUIZ_NOT_PUBLISHABLE",
                    "This quiz cannot be published yet: " + failures.size() + (failures.size() == 1 ? " thing needs" : " things need") + " fixing.", failures);
        }
        payoutGuard.require(quiz, quiz.getPricePaise()); // 409 PAYOUT_ACCOUNT_REQUIRED: a creator's paid quiz needs a ready payout account under Stripe
        quiz.moveTo(QuizStatus.PUBLISHED);
        quizzes.save(quiz);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_PUBLISHED, "QUIZ", id, "title=" + quiz.getTitle());
        publicEvents.quizChanged(quiz, actor.author());
        assignments.notifyExistingAssignments(quiz);
        return views.quiz(quiz, actor);
    }

    /** PUBLISHED to DRAFT, only while nobody has attempted the quiz. */
    @Transactional
    public QuizView unpublish(long id) {
        QuizActor actor = actors.current();
        Quiz quiz = editable(actor, id);
        if (quiz.getStatus() != QuizStatus.PUBLISHED) throw illegal(quiz.getStatus(), QuizStatus.DRAFT);
        if (results.existsByQuiz(quiz) || attempts.existsByQuizId(quiz.getQuizId())) {
            throw new ApiException(HttpStatus.CONFLICT, "QUIZ_HAS_ATTEMPTS",
                    "Students have already attempted this quiz, so it cannot go back to draft. Archive it instead.");
        }
        long versionBefore = quiz.getVersion();
        quiz.moveTo(QuizStatus.DRAFT);
        quizzes.save(quiz);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_UNPUBLISHED, "QUIZ", id, "title=" + quiz.getTitle());
        publicEvents.quizChanged(quiz, actor.author());
        examNotifications.quizWithdrawn(quiz, true, versionBefore, "The quiz was taken back by your college. You will be told if it is published again.", actor.author());
        return views.quiz(quiz, actor);
    }

    /** DRAFT or PUBLISHED to ARCHIVED (kept with its results, hidden from students). */
    @Transactional
    public QuizView archive(long id) {
        QuizActor actor = actors.current();
        Quiz quiz = editable(actor, id);
        if (quiz.getStatus() == QuizStatus.ARCHIVED) throw illegal(quiz.getStatus(), QuizStatus.ARCHIVED);
        boolean wasPublished = quiz.getStatus() == QuizStatus.PUBLISHED;
        long versionBefore = quiz.getVersion();
        quiz.moveTo(QuizStatus.ARCHIVED);
        quizzes.save(quiz);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_ARCHIVED, "QUIZ", id, "title=" + quiz.getTitle());
        publicEvents.quizChanged(quiz, actor.author());
        examNotifications.quizWithdrawn(quiz, wasPublished, versionBefore, "The quiz was archived by your college.", actor.author());
        return views.quiz(quiz, actor);
    }

    /** ARCHIVED back to DRAFT. */
    @Transactional
    public QuizView restore(long id) {
        QuizActor actor = actors.current();
        Quiz quiz = editable(actor, id);
        if (quiz.getStatus() != QuizStatus.ARCHIVED) throw illegal(quiz.getStatus(), QuizStatus.DRAFT);
        quiz.moveTo(QuizStatus.DRAFT);
        quizzes.save(quiz);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_RESTORED, "QUIZ", id, "title=" + quiz.getTitle());
        publicEvents.quizChanged(quiz, actor.author());
        return views.quiz(quiz, actor);
    }

    // ---------------------------------------------------------------- helpers

    private Quiz editable(QuizActor actor, long id) {
        Quiz quiz = management.load(actor, id);
        QuizManagementService.requireEditor(actor, quiz);
        return quiz;
    }

    private static ApiException illegal(QuizStatus from, QuizStatus to) {
        return new ApiException(HttpStatus.CONFLICT, "INVALID_TRANSITION", "A " + from + " quiz cannot move to " + to + ".");
    }

    private QuizPublishChecks.Facts facts(QuizActor actor, Quiz quiz) {
        List<QuizQuestion> ls = links.findByQuizIdOrderByPositionAscQuestionIdAsc(quiz.getQuizId());
        List<Question> qs = ls.isEmpty() ? List.of() : questions.findAllById(ls.stream().map(QuizQuestion::getQuestionId).toList());
        BigDecimal total = BigDecimal.ZERO;
        if (!ls.isEmpty()) {
            Object[] stats = links.statsOf(List.of(quiz.getQuizId())).stream().findFirst().orElse(null);
            if (stats != null) total = (BigDecimal) stats[2];
        }
        boolean taken = quizzes.existsByOwnerOrganisationIdAndSlugAndQuizIdNot(actor.organisationId(), quiz.getSlug(), quiz.getQuizId());
        return new QuizPublishChecks.Facts(qs, total, taken);
    }
}
