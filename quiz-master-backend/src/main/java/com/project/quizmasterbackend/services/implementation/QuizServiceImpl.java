package com.project.quizmasterbackend.services.implementation;

import com.project.quizmasterbackend.dto.LegacyQuizRequest;
import com.project.quizmasterbackend.dto.LegacyQuizView;
import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizResultRepository;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.services.LegacyQuizAccess;
import com.project.quizmasterbackend.services.PublicQuizEvents;
import com.project.quizmasterbackend.exceptions.ApiException;
import org.springframework.http.HttpStatus;
import com.project.quizmasterbackend.services.LegacyViews;
import com.project.quizmasterbackend.services.QuizService;
import com.project.quizmasterbackend.support.QuizSlugs;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional
public class QuizServiceImpl implements QuizService {

    private final QuizRepository quizRepository;
    private final CategoryRepository categoryRepository;
    private final QuizResultRepository quizResultRepository;
    private final QuizAttemptRepository attempts;
    private final QuizQuestionRepository links;
    private final QuestionRepository questions;
    private final LegacyQuizAccess access;
    private final LegacyViews views;
    private final AuditService audit;
    private final QuizActors actors;
    private final PublicQuizEvents publicEvents;
    private final com.project.quizmasterbackend.payments.PaymentRepository payments;

    public QuizServiceImpl(QuizRepository quizRepository, CategoryRepository categoryRepository,
                           QuizResultRepository quizResultRepository, QuizAttemptRepository attempts, QuizQuestionRepository links, QuestionRepository questions,
                           LegacyQuizAccess access, LegacyViews views, AuditService audit, QuizActors actors,
                           PublicQuizEvents publicEvents, com.project.quizmasterbackend.payments.PaymentRepository payments) {
        this.payments = payments;
        this.publicEvents = publicEvents;
        this.quizRepository = quizRepository;
        this.categoryRepository = categoryRepository;
        this.quizResultRepository = quizResultRepository;
        this.attempts = attempts;
        this.links = links;
        this.questions = questions;
        this.access = access;
        this.views = views;
        this.audit = audit;
        this.actors = actors;
    }

    private Category resolveCategory(LegacyQuizRequest.CategoryRef ref) {
        if (ref == null || ref.catId() == null) {
            throw new IllegalArgumentException("category.catId is required");
        }
        return categoryRepository.findById(ref.catId()).orElseThrow(() -> new NotFoundException("Category", ref.catId()));
    }

    @Override
    public LegacyQuizView addQuiz(LegacyQuizRequest request) {
        QuizActor actor = actors.platform();
        Quiz quiz = new Quiz();
        quiz.setOwnerOrganisationId(actor.organisationId());
        quiz.setCreatedBy(actor.author());
        quiz.setTitle(request.title());
        quiz.setDescription(request.description());
        quiz.setCategory(resolveCategory(request.category()));
        quiz.setVisibility(QuizVisibility.PLATFORM_MEMBERS);
        quiz.setSlug(QuizSlugs.unique(request.title(), s -> quizRepository.existsByOwnerOrganisationIdAndSlug(actor.organisationId(), s)));
        applyActive(quiz, request.isActive());
        quizRepository.save(quiz);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_CREATED, "QUIZ", quiz.getQuizId(), "title=" + quiz.getTitle() + ", legacy");
        return views.quiz(quiz);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LegacyQuizView> getQuizzes() {
        long platform = access.platformId();
        List<Quiz> list = access.isAdmin()
                ? quizRepository.findByOwnerOrganisationIdOrderByQuizId(platform)
                : quizRepository.findByOwnerOrganisationIdAndStatusOrderByQuizId(platform, QuizStatus.PUBLISHED).stream()
                        .filter(access::canSee).filter(access::listable).toList();
        return views.quizzes(list);
    }

    @Override
    @Transactional(readOnly = true)
    public LegacyQuizView getQuiz(Long quizId) {
        return views.quiz(requireVisible(quizId));
    }

    @Override
    @Transactional(readOnly = true)
    public Quiz requireVisible(Long quizId) {
        return access.require(quizRepository.findById(quizId).orElse(null), quizId);
    }

    @Override
    public LegacyQuizView updateQuiz(Long quizId, LegacyQuizRequest changes) {
        QuizActor actor = actors.platform();
        Quiz existing = access.requireManageable(quizRepository.findById(quizId).orElse(null), quizId);
        QuizStatus before = existing.getStatus();
        existing.setTitle(changes.title());
        existing.setDescription(changes.description());
        if (!changes.isActive() && existing.getStatus() == QuizStatus.PUBLISHED
                && (quizResultRepository.existsByQuiz(existing) || attempts.existsByQuizId(quizId))) {
            // Same rule as the new quiz builder: a quiz students have attempted cannot go back to draft.
            throw new ApiException(HttpStatus.CONFLICT, "QUIZ_HAS_ATTEMPTS",
                    "Students have already attempted this quiz, so it cannot go back to draft. Archive it instead.");
        }
        applyActive(existing, changes.isActive());
        existing.setCategory(resolveCategory(changes.category()));
        quizRepository.save(existing);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_UPDATED, "QUIZ", quizId, "title=" + existing.getTitle() + ", legacy");
        publicEvents.quizChanged(existing, actor.author());
        if (before != existing.getStatus()) {
            AuditAction moved = existing.getStatus() == QuizStatus.PUBLISHED ? AuditAction.QUIZ_PUBLISHED : AuditAction.QUIZ_UNPUBLISHED;
            audit.record(actor.author(), actor.organisationId(), moved, "QUIZ", quizId, "legacy isActive flag");
        }
        return views.quiz(existing);
    }

    @Override
    public void deleteQuiz(Long quizId) {
        QuizActor actor = actors.platform();
        Quiz existing = access.requireManageable(quizRepository.findById(quizId).orElse(null), quizId);
        if (quizResultRepository.existsByQuiz(existing) || attempts.existsByQuizId(quizId)) {
            throw new ConflictException("Quiz already has student results and cannot be deleted. Unpublish it instead.");
        }
        if (payments.existsByQuizId(quizId)) {
            throw new ConflictException("Quiz has payments and cannot be deleted. Unpublish it instead.");
        }
        // Before the bank, deleting a quiz deleted its questions: the platform questions used only by this quiz still go with it.
        List<Long> own = links.questionIdsOnlyIn(quizId);
        quizRepository.delete(existing);
        quizRepository.flush();
        List<Question> orphans = questions.findAllById(own).stream()
                .filter(q -> q.getOwnerOrganisationId() == actor.organisationId()).collect(Collectors.toList());
        questions.deleteAll(orphans);
        publicEvents.homeChanged();
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_DELETED, "QUIZ", quizId, "title=" + existing.getTitle() + ", questions=" + orphans.size());
    }

    @Override
    @Transactional(readOnly = true)
    public List<LegacyQuizView> getQuizByCategory(Long catId) {
        Category category = categoryRepository.findById(catId).orElseThrow(() -> new NotFoundException("Category", catId));
        List<Category> wanted = new ArrayList<>(categoryRepository.findByParentId(catId));
        wanted.add(category);
        long platform = access.platformId();
        List<Quiz> list = access.isAdmin()
                ? quizRepository.findByOwnerOrganisationIdAndCategoryInOrderByQuizId(platform, wanted)
                : quizRepository.findByOwnerOrganisationIdAndStatusAndCategoryInOrderByQuizId(platform, QuizStatus.PUBLISHED, wanted).stream()
                        .filter(access::canSee).filter(access::listable).toList();
        return views.quizzes(list);
    }

    /** The old isActive flag: true publishes a DRAFT, false unpublishes a PUBLISHED quiz; an ARCHIVED quiz stays archived (409 if publishing it). */
    private static void applyActive(Quiz quiz, boolean active) {
        if (active && quiz.getStatus() != QuizStatus.PUBLISHED) quiz.moveTo(QuizStatus.PUBLISHED);
        else if (!active && quiz.getStatus() == QuizStatus.PUBLISHED) quiz.moveTo(QuizStatus.DRAFT);
    }
}
