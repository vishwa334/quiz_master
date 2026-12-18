package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.QuestionRequest;
import com.project.quizmasterbackend.dto.QuestionView;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionAcceptedAnswer;
import com.project.quizmasterbackend.models.QuestionOption;
import com.project.quizmasterbackend.models.QuestionStatus;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.MediaAssetRepository;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.QuestionRules;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The question bank of the caller's organisation. A college shares one bank between its teachers and admins (everyone sees
 * every active question; the author or a college admin edits); a creator or the platform has a bank of their own.
 * Another organisation's question is a 404. A question in a PUBLISHED quiz cannot be edited or archived (409
 * QUESTION_IN_PUBLISHED_QUIZ): duplicate it instead.
 */
@Service
public class QuestionBankService {

    private final QuestionRepository questions;
    private final QuizQuestionRepository links;
    private final CategoryRepository categories;
    private final CategoryTreeService categoryTree;
    private final MediaAssetRepository media;
    private final AuditService audit;
    private final QuizActors actors;
    private final CatalogViews views;

    public QuestionBankService(QuestionRepository questions, QuizQuestionRepository links, CategoryRepository categories,
                               CategoryTreeService categoryTree, MediaAssetRepository media, AuditService audit,
                               QuizActors actors, CatalogViews views) {
        this.questions = questions;
        this.links = links;
        this.categories = categories;
        this.categoryTree = categoryTree;
        this.media = media;
        this.audit = audit;
        this.actors = actors;
        this.views = views;
    }

    // ---------------------------------------------------------------- read

    @Transactional(readOnly = true)
    public CursorPage<QuestionView> list(QuestionType type, Long categoryId, String q, boolean mine, QuestionStatus status,
                                         Long cursor, int limit) {
        QuizActor actor = actors.current();
        List<Long> categoryIds = categoryId == null ? null : categories.findIdWithChildren(categoryId);
        Specification<Question> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("ownerOrganisationId"), actor.organisationId()));
            p.add(cb.equal(root.get("status"), status == null ? QuestionStatus.ACTIVE : status));
            if (type != null) p.add(cb.equal(root.get("type"), type));
            if (categoryIds != null) p.add(categoryIds.isEmpty() ? cb.disjunction() : root.get("categoryId").in(categoryIds));
            if (mine) p.add(actor.author() == null ? cb.disjunction() : cb.equal(root.get("createdBy"), actor.author()));
            if (SpecSupport.hasText(q)) p.add(SpecSupport.containsIgnoreCase(cb, root.get("content"), SpecSupport.containsPattern(q)));
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<Question> rows = CursorPaging.fetch(questions, spec, "quesId", cursor, limit);
        return CursorPaging.page(rows, limit, Question::getQuesId, page -> views.questions(page, actor));
    }

    @Transactional(readOnly = true)
    public QuestionView get(long id) {
        QuizActor actor = actors.current();
        return views.question(load(actor, id), actor);
    }

    // ---------------------------------------------------------------- write

    @Transactional
    public QuestionView create(QuestionRequest req) {
        QuizActor actor = actors.current();
        return views.question(createInBank(actor, req.toDraft(), null), actor);
    }

    /** Validates and stores a new question in the actor's bank (used by the API, the quiz builder and the CSV import). */
    @Transactional
    public Question createInBank(QuizActor actor, QuestionRules.Draft raw, String auditNote) {
        QuestionRules.Draft d = QuestionRules.require(raw);
        checkCategory(d);
        checkImage(actor, d.imageKey(), null);
        Question q = new Question();
        q.setOwnerOrganisationId(actor.organisationId());
        q.setCreatedBy(actor.author());
        apply(q, d);
        questions.save(q);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUESTION_CREATED, "QUESTION", q.getQuesId(),
                "type=" + q.getType() + (auditNote == null ? "" : ", " + auditNote));
        return q;
    }

    @Transactional
    public QuestionView update(long id, QuestionRequest req) {
        QuizActor actor = actors.current();
        Question q = load(actor, id);
        requireEditable(actor, q);
        QuestionRules.Draft d = QuestionRules.require(req.toDraft());
        checkCategory(d);
        checkImage(actor, d.imageKey(), q.getImageKey());
        apply(q, d);
        questions.save(q);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUESTION_UPDATED, "QUESTION", id, "type=" + q.getType());
        return views.question(q, actor);
    }

    @Transactional
    public QuestionView archive(long id) {
        QuizActor actor = actors.current();
        Question q = load(actor, id);
        if (!actor.canEdit(q.getCreatedBy())) throw new AccessDeniedException("Only the author or an admin can archive this question");
        if (q.getStatus() == QuestionStatus.ARCHIVED) return views.question(q, actor);
        requireNotInPublishedQuiz(q);
        q.setStatus(QuestionStatus.ARCHIVED);
        questions.save(q);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUESTION_ARCHIVED, "QUESTION", id, null);
        return views.question(q, actor);
    }

    /** An editable copy owned by the caller. Anyone who can see the question can duplicate it (also an archived one). */
    @Transactional
    public QuestionView duplicate(long id) {
        QuizActor actor = actors.current();
        Question source = load(actor, id);
        Question copy = new Question();
        copy.setOwnerOrganisationId(actor.organisationId());
        copy.setCreatedBy(actor.author());
        copy.setType(source.getType());
        copy.setContent(source.getContent());
        copy.setMarks(source.getMarks());
        copy.setNegativeMarks(source.getNegativeMarks());
        copy.setExplanation(source.getExplanation());
        copy.setImageKey(source.getImageKey());
        copy.setCategoryId(source.getCategoryId());
        for (QuestionOption o : source.getOptions()) copy.getOptions().add(new QuestionOption(copy, o.getPosition(), o.getText(), o.isCorrect()));
        for (QuestionAcceptedAnswer a : source.getAcceptedAnswers()) copy.getAcceptedAnswers().add(new QuestionAcceptedAnswer(copy, a.getAnswer(), a.isCaseSensitive()));
        questions.save(copy);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUESTION_CREATED, "QUESTION", copy.getQuesId(), "duplicate of " + id);
        return views.question(copy, actor);
    }

    // ---------------------------------------------------------------- shared rules

    /** The question when it belongs to the actor's organisation, else 404 (also for another organisation's id). */
    public Question load(QuizActor actor, long id) {
        return questions.findByQuesIdAndOwnerOrganisationId(id, actor.organisationId())
                .orElseThrow(() -> new NotFoundException("Question", id));
    }

    /** 403 for a teacher editing a colleague's question; 409 when archived or used in a published quiz. */
    public void requireEditable(QuizActor actor, Question q) {
        if (!actor.canEdit(q.getCreatedBy())) throw new AccessDeniedException("Only the author or an admin can edit this question");
        if (q.getStatus() == QuestionStatus.ARCHIVED) {
            throw new ApiException(HttpStatus.CONFLICT, "QUESTION_ARCHIVED", "This question is archived; duplicate it to get an editable copy");
        }
        requireNotInPublishedQuiz(q);
    }

    private void requireNotInPublishedQuiz(Question q) {
        if (links.usedInPublishedQuiz(q.getQuesId())) {
            throw new ApiException(HttpStatus.CONFLICT, "QUESTION_IN_PUBLISHED_QUIZ",
                    "This question is in a published quiz. Unpublish the quiz first, or duplicate the question.");
        }
    }

    private void checkCategory(QuestionRules.Draft d) {
        categoryTree.requireActive(d.categoryId());
    }

    /** Question images come from the caller's own media: a creator's library or the platform library; colleges have none yet. */
    private void checkImage(QuizActor actor, String key, String current) {
        if (key == null || key.equals(current)) return;
        boolean ok = switch (actor.kind()) {
            case CREATOR -> media.existsByStorageKeyAndOrganisationId(key, actor.organisationId());
            case PLATFORM -> media.findByStorageKey(key).map(a -> a.getOrganisationId() == null).orElse(false);
            case COLLEGE -> false;
        };
        if (!ok) throw new FieldValidationException("imageKey", actor.kind() == QuizActor.Kind.COLLEGE
                ? "Images are not available for college questions yet" : "Choose an image from your own media");
    }

    /** Copies the cleaned draft onto the entity; options are updated in place by position so the unique key never clashes. */
    public void apply(Question q, QuestionRules.Draft d) {
        q.setType(d.type());
        q.setContent(d.content());
        q.setMarks(d.marks());
        q.setNegativeMarks(d.negativeMarks());
        q.setExplanation(d.explanation());
        q.setImageKey(d.imageKey());
        q.setCategoryId(d.categoryId());

        Map<Integer, QuestionOption> byPosition = new HashMap<>();
        for (QuestionOption o : q.getOptions()) byPosition.put(o.getPosition(), o);
        List<QuestionOption> keep = new ArrayList<>();
        for (int i = 0; i < d.options().size(); i++) {
            QuestionRules.Option in = d.options().get(i);
            QuestionOption o = byPosition.get(i + 1);
            if (o == null) {
                o = new QuestionOption(q, i + 1, in.text(), in.correct());
                q.getOptions().add(o);
            } else {
                o.setText(in.text());
                o.setCorrect(in.correct());
            }
            keep.add(o);
        }
        q.getOptions().removeIf(o -> !keep.contains(o));

        q.getAcceptedAnswers().clear();
        for (QuestionRules.Answer a : d.acceptedAnswers()) q.getAcceptedAnswers().add(new QuestionAcceptedAnswer(q, a.answer(), a.caseSensitive()));
    }
}
