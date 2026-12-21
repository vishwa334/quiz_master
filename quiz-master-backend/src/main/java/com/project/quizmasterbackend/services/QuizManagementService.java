package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.QuestionRequest;
import com.project.quizmasterbackend.dto.QuestionView;
import com.project.quizmasterbackend.dto.QuizQuestionView;
import com.project.quizmasterbackend.dto.QuizQuestionsRequest;
import com.project.quizmasterbackend.dto.QuizRequest;
import com.project.quizmasterbackend.dto.QuizView;
import com.project.quizmasterbackend.dto.SlugAvailabilityView;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.payments.PublishPayoutGuard;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionStatus;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizQuestion;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.QuizRules;
import com.project.quizmasterbackend.support.QuizSlugs;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Quizzes of the caller's organisation: create, edit, duplicate and choose their questions. Everything is scoped to the
 * organisation of the token (platform admin: the platform organisation); another organisation's id is a 404. A teacher
 * edits only their own quizzes (403 otherwise); a college admin, a creator and the platform admin edit all of theirs.
 * New quizzes are DRAFT. Publishing, unpublishing, archiving and assigning are separate steps (piece 6c).
 */
@Service
public class QuizManagementService {

    public static final int MAX_QUESTIONS = 500;

    private final QuizRepository quizzes;
    private final QuestionRepository questions;
    private final QuizQuestionRepository links;
    private final CategoryRepository categories;
    private final CategoryTreeService categoryTree;
    private final QuestionBankService bank;
    private final AuditService audit;
    private final QuizActors actors;
    private final CatalogViews views;
    private final PublicSlugService publicSlugs;
    private final PublicQuizEvents publicEvents;
    private final ExamNotifications examNotifications;
    private final PublishPayoutGuard payoutGuard;

    public QuizManagementService(QuizRepository quizzes, QuestionRepository questions, QuizQuestionRepository links,
                                 CategoryRepository categories, CategoryTreeService categoryTree, QuestionBankService bank,
                                 AuditService audit, QuizActors actors, CatalogViews views, PublicSlugService publicSlugs,
                                 PublicQuizEvents publicEvents, ExamNotifications examNotifications, PublishPayoutGuard payoutGuard) {
        this.payoutGuard = payoutGuard;
        this.examNotifications = examNotifications;
        this.publicSlugs = publicSlugs;
        this.publicEvents = publicEvents;
        this.quizzes = quizzes;
        this.questions = questions;
        this.links = links;
        this.categories = categories;
        this.categoryTree = categoryTree;
        this.bank = bank;
        this.audit = audit;
        this.actors = actors;
        this.views = views;
    }

    // ---------------------------------------------------------------- read

    @Transactional(readOnly = true)
    public CursorPage<QuizView> list(QuizStatus status, QuizVisibility visibility, Long categoryId, String q, boolean mine,
                                     Long cursor, int limit) {
        QuizActor actor = actors.current();
        List<Long> categoryIds = categoryId == null ? null : categories.findIdWithChildren(categoryId);
        Specification<Quiz> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("ownerOrganisationId"), actor.organisationId()));
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (visibility != null) p.add(cb.equal(root.get("visibility"), visibility));
            if (categoryIds != null) p.add(categoryIds.isEmpty() ? cb.disjunction() : root.get("category").get("catId").in(categoryIds));
            if (mine) p.add(actor.author() == null ? cb.disjunction() : cb.equal(root.get("createdBy"), actor.author()));
            if (SpecSupport.hasText(q)) p.add(SpecSupport.containsIgnoreCase(cb, root.get("title"), SpecSupport.containsPattern(q)));
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<Quiz> rows = CursorPaging.fetch(quizzes, spec, "quizId", cursor, limit);
        return CursorPaging.page(rows, limit, Quiz::getQuizId, page -> views.quizzes(page, actor));
    }

    @Transactional(readOnly = true)
    public QuizView get(long id) {
        QuizActor actor = actors.current();
        return views.quiz(load(actor, id), actor);
    }

    // ---------------------------------------------------------------- create, edit, duplicate

    @Transactional
    public QuizView create(QuizRequest req) {
        QuizActor actor = actors.current();
        QuizRules.Settings s = QuizRules.require(req.toSettings(), actor.kind());
        Quiz quiz = new Quiz();
        quiz.setOwnerOrganisationId(actor.organisationId());
        quiz.setCreatedBy(actor.author());
        quiz.setCategory(categoryTree.requireActive(req.categoryId()));
        apply(quiz, s, actor, s.slug());
        quizzes.save(quiz);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_CREATED, "QUIZ", quiz.getQuizId(), "title=" + quiz.getTitle());
        return views.quiz(quiz, actor);
    }

    @Transactional
    public QuizView update(long id, QuizRequest req) {
        QuizActor actor = actors.current();
        Quiz quiz = load(actor, id);
        requireEditor(actor, quiz);
        if (quiz.getStatus() == QuizStatus.ARCHIVED) throw locked("QUIZ_ARCHIVED", "This quiz is archived. Restore it before editing.");
        if (req.version() != null && req.version() != quiz.getVersion()) {
            throw new ApiException(HttpStatus.CONFLICT, "STALE_QUIZ", "This quiz was changed by someone else. Reload it and try again.");
        }
        QuizRules.Settings s = QuizRules.require(req.toSettings(), actor.kind());
        quiz.setCategory(req.categoryId() == null ? null
                : (quiz.getCategory() != null && quiz.getCategory().getCatId().equals(req.categoryId()) ? quiz.getCategory() : categoryTree.requireActive(req.categoryId())));
        if (s.passMarks() != null) {
            Object[] stats = links.statsOf(List.of(id)).stream().findFirst().orElse(null);
            BigDecimal total = stats == null ? BigDecimal.ZERO : (BigDecimal) stats[2];
            if (total.signum() > 0 && s.passMarks().compareTo(total) > 0) {
                throw new FieldValidationException("passMarks", "Pass marks cannot be more than the total marks (" + total.stripTrailingZeros().toPlainString() + ")");
            }
        }
        // A published quiz that gets a price is put on sale now: same payout-account rule as publishing a paid quiz.
        if (quiz.getStatus() == QuizStatus.PUBLISHED && quiz.getPricePaise() == 0 && s.pricePaise() > 0) payoutGuard.require(quiz, s.pricePaise());
        java.time.Instant oldStarts = quiz.getStartsAt(), oldEnds = quiz.getEndsAt();
        long versionBefore = quiz.getVersion();
        apply(quiz, s, actor, s.slug() == null ? quiz.getSlug() : s.slug());
        quizzes.save(quiz);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_UPDATED, "QUIZ", id, "title=" + quiz.getTitle());
        examNotifications.windowChanged(quiz, oldStarts, oldEnds, versionBefore, actor.author()); // set or changed exam window of a published, assigned quiz
        publicEvents.quizChanged(quiz, actor.author()); // a published quiz that became PUBLIC gets its link; the home rows refresh
        return views.quiz(quiz, actor);
    }

    // ---------------------------------------------------------------- public link (Phase 7)

    /** Whether the link could be used for the quiz (quizId, when given, is the quiz being edited; another organisation's id is a 404). */
    @Transactional(readOnly = true)
    public SlugAvailabilityView publicSlugAvailable(String slug, Long quizId) {
        QuizActor actor = actors.current();
        Quiz own = quizId == null ? null : load(actor, quizId);
        QuizSlugs.Problem p = publicSlugs.problem(QuizSlugs.normalise(slug), own);
        return p == null ? new SlugAvailabilityView(true, null, null) : new SlugAvailabilityView(false, p.name(), p.message());
    }

    /**
     * Sets or changes the quiz's public link (only for a PUBLIC quiz; the first link may be reserved before publishing).
     * A change is allowed once every 30 days; the old link keeps redirecting.
     */
    @Transactional
    public QuizView changePublicSlug(long id, String slug) {
        QuizActor actor = actors.current();
        Quiz quiz = load(actor, id);
        requireEditor(actor, quiz);
        if (quiz.getStatus() == QuizStatus.ARCHIVED) throw locked("QUIZ_ARCHIVED", "This quiz is archived. Restore it before editing.");
        if (quiz.getVisibility() != QuizVisibility.PUBLIC) {
            throw new ApiException(HttpStatus.CONFLICT, "QUIZ_NOT_PUBLIC", "Only a public quiz has a public link. Set its visibility to Public first.");
        }
        publicSlugs.change(quiz, slug, actor.author(), actor.organisationId());
        quizzes.save(quiz);
        publicEvents.quizChanged(quiz, actor.author());
        return views.quiz(quiz, actor);
    }

    /** A new DRAFT quiz with the same settings and the same questions, owned by the caller. */
    @Transactional
    public QuizView duplicate(long id) {
        QuizActor actor = actors.current();
        Quiz source = load(actor, id);
        Quiz copy = new Quiz();
        copy.setOwnerOrganisationId(actor.organisationId());
        copy.setCreatedBy(actor.author());
        copy.setCategory(source.getCategory());
        String title = source.getTitle().length() > 245 ? source.getTitle().substring(0, 245) : source.getTitle();
        copy.setTitle(title + " (copy)");
        copy.setSlug(QuizSlugs.unique(copy.getTitle(), s -> quizzes.existsByOwnerOrganisationIdAndSlug(actor.organisationId(), s)));
        copy.setDescription(source.getDescription());
        copy.setInstructions(source.getInstructions());
        copy.setVisibility(source.getVisibility());
        copy.setDifficulty(source.getDifficulty());
        copy.setDurationMinutes(source.getDurationMinutes());
        copy.setStartsAt(source.getStartsAt());
        copy.setEndsAt(source.getEndsAt());
        copy.setMaxAttempts(source.getMaxAttempts());
        copy.setPassMarks(source.getPassMarks());
        copy.setNegativeMarking(source.isNegativeMarking());
        copy.setShuffleQuestions(source.isShuffleQuestions());
        copy.setShuffleOptions(source.isShuffleOptions());
        copy.setHoldResults(source.isHoldResults());
        copy.setShowGrades(source.isShowGrades());
        copy.setReviewMode(source.getReviewMode());
        copy.setPricePaise(source.getPricePaise());
        copy.setCurrency(source.getCurrency());
        quizzes.save(copy);
        List<QuizQuestion> copied = links.findByQuizIdOrderByPositionAscQuestionIdAsc(id).stream()
                .map(l -> new QuizQuestion(copy.getQuizId(), l.getQuestionId(), l.getPosition(), l.getMarksOverride())).toList();
        links.saveAll(copied);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_CREATED, "QUIZ", copy.getQuizId(), "duplicate of " + id);
        return views.quiz(copy, actor);
    }

    // ---------------------------------------------------------------- questions of a quiz

    @Transactional(readOnly = true)
    public List<QuizQuestionView> questionsOf(long id) {
        QuizActor actor = actors.current();
        load(actor, id);
        return questionViews(actor, links.findByQuizIdOrderByPositionAscQuestionIdAsc(id));
    }

    /** Replaces the quiz's ordered question list (add, remove, reorder, marks override) in one step. */
    @Transactional
    public List<QuizQuestionView> setQuestions(long id, QuizQuestionsRequest req) {
        QuizActor actor = actors.current();
        Quiz quiz = load(actor, id);
        requireEditor(actor, quiz);
        requireDraft(quiz);

        List<QuizQuestionsRequest.Item> items = req.questions();
        Map<String, String> err = new LinkedHashMap<>();
        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            QuizQuestionsRequest.Item it = items.get(i);
            if (!ids.add(it.questionId())) err.put("questions[" + i + "].questionId", "This question is listed twice");
            BigDecimal m = it.marksOverride();
            if (m != null && (m.signum() <= 0 || m.compareTo(BigDecimal.valueOf(1000)) > 0 || m.stripTrailingZeros().scale() > 2)) {
                err.put("questions[" + i + "].marksOverride", "Marks must be above 0 and at most 1000, with at most 2 decimals");
            }
        }
        if (!err.isEmpty()) throw new FieldValidationException(err);

        Map<Long, Question> found = questions.findAllById(ids).stream()
                .filter(q -> q.getOwnerOrganisationId() == actor.organisationId())
                .collect(Collectors.toMap(Question::getQuesId, Function.identity()));
        Map<Long, QuizQuestion> existing = links.findByQuizIdOrderByPositionAscQuestionIdAsc(id).stream()
                .collect(Collectors.toMap(QuizQuestion::getQuestionId, Function.identity()));
        for (int i = 0; i < items.size(); i++) {
            Long qid = items.get(i).questionId();
            Question q = found.get(qid);
            if (q == null) throw new NotFoundException("Question", qid);
            if (q.getStatus() != QuestionStatus.ACTIVE && !existing.containsKey(qid)) {
                err.put("questions[" + i + "].questionId", "This question is archived");
            }
        }
        if (!err.isEmpty()) throw new FieldValidationException(err);

        List<QuizQuestion> toSave = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            QuizQuestionsRequest.Item it = items.get(i);
            QuizQuestion link = existing.remove(it.questionId());
            if (link == null) link = new QuizQuestion(id, it.questionId(), i + 1, it.marksOverride());
            link.setPosition(i + 1);
            link.setMarksOverride(it.marksOverride());
            toSave.add(link);
        }
        links.deleteAll(existing.values());
        links.saveAll(toSave);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_UPDATED, "QUIZ", id, "questions=" + items.size());
        return questionViews(actor, links.findByQuizIdOrderByPositionAscQuestionIdAsc(id));
    }

    /** Creates a question in the bank and adds it at the end of the quiz in one step. */
    @Transactional
    public QuizQuestionView addNewQuestion(long id, QuestionRequest req) {
        QuizActor actor = actors.current();
        Quiz quiz = load(actor, id);
        requireEditor(actor, quiz);
        requireDraft(quiz);
        if (links.findByQuizIdOrderByPositionAscQuestionIdAsc(id).size() >= MAX_QUESTIONS) {
            throw new ApiException(HttpStatus.CONFLICT, "QUIZ_FULL", "A quiz can have at most " + MAX_QUESTIONS + " questions");
        }
        Question q = bank.createInBank(actor, req.toDraft(), "quiz=" + id);
        QuizQuestion link = links.save(new QuizQuestion(id, q.getQuesId(), links.maxPosition(id) + 1, null));
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUIZ_UPDATED, "QUIZ", id, "added question " + q.getQuesId());
        return questionViews(actor, List.of(link)).get(0);
    }

    // ---------------------------------------------------------------- shared rules

    /** The quiz when it belongs to the actor's organisation, else 404. */
    Quiz load(QuizActor actor, long id) {
        return quizzes.findByQuizIdAndOwnerOrganisationId(id, actor.organisationId()).orElseThrow(() -> new NotFoundException("Quiz", id));
    }

    static void requireEditor(QuizActor actor, Quiz quiz) {
        if (!actor.canEdit(quiz.getCreatedBy())) throw new AccessDeniedException("Only the author or an admin can change this quiz");
    }

    /** Questions and marks change only while the quiz is a DRAFT. */
    private static void requireDraft(Quiz quiz) {
        if (quiz.getStatus() == QuizStatus.PUBLISHED) throw locked("QUIZ_PUBLISHED", "This quiz is published. Unpublish it before changing its questions or marks.");
        if (quiz.getStatus() == QuizStatus.ARCHIVED) throw locked("QUIZ_ARCHIVED", "This quiz is archived. Restore it before editing.");
    }

    private static ApiException locked(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private void apply(Quiz quiz, QuizRules.Settings s, QuizActor actor, String wantedSlug) {
        quiz.setTitle(s.title());
        quiz.setDescription(s.description());
        quiz.setInstructions(s.instructions());
        quiz.setDifficulty(s.difficulty());
        quiz.setVisibility(s.visibility());
        quiz.setDurationMinutes(s.durationMinutes());
        quiz.setStartsAt(s.startsAt());
        quiz.setEndsAt(s.endsAt());
        quiz.setMaxAttempts(s.maxAttempts());
        quiz.setPassMarks(s.passMarks());
        quiz.setNegativeMarking(s.negativeMarking());
        quiz.setShuffleQuestions(s.shuffleQuestions());
        quiz.setShuffleOptions(s.shuffleOptions());
        quiz.setHoldResults(s.holdResults());
        quiz.setShowGrades(s.showGrades());
        quiz.setReviewMode(s.reviewMode());
        quiz.setPricePaise(s.pricePaise());
        quiz.setCurrency(s.currency());
        Long id = quiz.getQuizId();
        if (wantedSlug == null) {
            quiz.setSlug(QuizSlugs.unique(s.title(), x -> quizzes.existsByOwnerOrganisationIdAndSlug(actor.organisationId(), x)));
        } else if (!wantedSlug.equals(quiz.getSlug())) {
            boolean taken = id == null ? quizzes.existsByOwnerOrganisationIdAndSlug(actor.organisationId(), wantedSlug)
                    : quizzes.existsByOwnerOrganisationIdAndSlugAndQuizIdNot(actor.organisationId(), wantedSlug, id);
            if (taken) throw new ApiException(HttpStatus.CONFLICT, "SLUG_TAKEN", "This link name is already used by another of your quizzes");
            quiz.setSlug(wantedSlug);
        }
    }

    private List<QuizQuestionView> questionViews(QuizActor actor, List<QuizQuestion> ls) {
        if (ls.isEmpty()) return List.of();
        Map<Long, Question> byId = questions.findAllById(ls.stream().map(QuizQuestion::getQuestionId).toList()).stream()
                .collect(Collectors.toMap(Question::getQuesId, Function.identity()));
        List<Question> ordered = ls.stream().map(l -> byId.get(l.getQuestionId())).toList();
        List<QuestionView> qv = views.questions(ordered, actor);
        List<QuizQuestionView> out = new ArrayList<>(ls.size());
        for (int i = 0; i < ls.size(); i++) {
            QuizQuestion l = ls.get(i);
            QuestionView v = qv.get(i);
            out.add(new QuizQuestionView(l.getPosition(), l.getQuestionId(), l.getMarksOverride(),
                    l.getMarksOverride() != null ? l.getMarksOverride() : v.marks(), v));
        }
        return out;
    }
}
