package com.project.quizmasterbackend.services.implementation;

import com.project.quizmasterbackend.dto.LegacyQuestionRequest;
import com.project.quizmasterbackend.dto.LegacyQuizView;
import com.project.quizmasterbackend.dto.QuestionResponse;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionStatus;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizQuestion;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.services.LegacyQuizAccess;
import com.project.quizmasterbackend.services.LegacyViews;
import com.project.quizmasterbackend.services.QuestionBankService;
import com.project.quizmasterbackend.services.QuestionService;
import com.project.quizmasterbackend.support.LegacyShapes;
import com.project.quizmasterbackend.support.QuestionRules;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class QuestionServiceImpl implements QuestionService {

    private final QuestionRepository questionRepository;
    private final QuizRepository quizRepository;
    private final QuizQuestionRepository links;
    private final QuestionBankService bank;
    private final LegacyQuizAccess access;
    private final LegacyViews views;
    private final AuditService audit;
    private final QuizActors actors;

    public QuestionServiceImpl(QuestionRepository questionRepository, QuizRepository quizRepository, QuizQuestionRepository links,
                               QuestionBankService bank, LegacyQuizAccess access, LegacyViews views, AuditService audit, QuizActors actors) {
        this.questionRepository = questionRepository;
        this.quizRepository = quizRepository;
        this.links = links;
        this.bank = bank;
        this.access = access;
        this.views = views;
        this.audit = audit;
        this.actors = actors;
    }

    private Quiz resolveQuiz(LegacyQuestionRequest.QuizRef ref) {
        if (ref == null || ref.quizId() == null) {
            throw new IllegalArgumentException("quiz.quizId is required");
        }
        return access.requireManageable(quizRepository.findById(ref.quizId()).orElse(null), ref.quizId());
    }

    /** The four option fields as a question draft: blank options are skipped and the answer must point to a filled one. */
    private static QuestionRules.Draft draftOf(LegacyQuestionRequest r, Question existing) {
        String[] texts = {r.option1(), r.option2(), r.option3(), r.option4()};
        int answerAt = Integer.parseInt(r.answer().substring(6)) - 1;
        if (texts[answerAt] == null || texts[answerAt].isBlank()) {
            throw new FieldValidationException("answer", "answer must point to an option that has text");
        }
        List<QuestionRules.Option> options = new ArrayList<>();
        for (int i = 0; i < 4; i++) if (texts[i] != null && !texts[i].isBlank()) options.add(new QuestionRules.Option(texts[i], i == answerAt));
        return new QuestionRules.Draft(QuestionType.SINGLE_CHOICE, r.content(),
                existing == null ? null : existing.getMarks(), existing == null ? null : existing.getNegativeMarks(),
                existing == null ? null : existing.getExplanation(), existing == null ? null : existing.getImageKey(),
                existing == null ? null : existing.getCategoryId(), options, List.of());
    }

    @Override
    public QuestionResponse addQuestion(LegacyQuestionRequest request) {
        QuizActor actor = actors.platform();
        Quiz quiz = resolveQuiz(request.quiz());
        Question q = bank.createInBank(actor, draftOf(request, null), "legacy, quiz=" + quiz.getQuizId());
        q.setImage(request.image());
        questionRepository.save(q);
        links.save(new QuizQuestion(quiz.getQuizId(), q.getQuesId(), links.maxPosition(quiz.getQuizId()) + 1, null));
        return QuestionResponse.forAdmin(q, views.quiz(quiz));
    }

    @Override
    @Transactional(readOnly = true)
    public List<QuestionResponse> getQuestions() {
        List<Quiz> visible = visibleQuizzes();
        if (visible.isEmpty()) return List.of();
        Map<Long, LegacyQuizView> quizViews = views.quizzes(visible).stream().collect(Collectors.toMap(LegacyQuizView::quizId, Function.identity()));
        List<QuizQuestion> ls = links.findByQuizIdInOrderByQuizIdAscPositionAscQuestionIdAsc(quizViews.keySet());
        Map<Long, Question> byId = questionRepository.findAllById(ls.stream().map(QuizQuestion::getQuestionId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Question::getQuesId, Function.identity()));
        // A question appears once, under the first quiz that holds it; the list is ordered by question id like before.
        Map<Long, QuestionResponse> out = new LinkedHashMap<>();
        for (QuizQuestion l : ls) {
            Question q = byId.get(l.getQuestionId());
            if (q == null || out.containsKey(q.getQuesId()) || !LegacyShapes.compatible(q)) continue;
            out.put(q.getQuesId(), shapeWith(q, quizViews.get(l.getQuizId()), l.getMarksOverride()));
        }
        return out.values().stream().sorted(Comparator.comparing(QuestionResponse::getQuesId)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public QuestionResponse getQuestion(Long quesId) {
        Question q = questionRepository.findById(quesId).filter(LegacyShapes::compatible)
                .orElseThrow(() -> new NotFoundException("Question", quesId));
        // The caller must be allowed to take (or, as staff, see) a quiz that holds the question: an exam that has not
        // opened yet must not give its questions away one by one.
        ApiException blocked = null;
        for (QuizQuestion l : links.findByQuestionIdIn(List.of(quesId))) {
            Quiz quiz = quizRepository.findById(l.getQuizId()).orElse(null);
            if (quiz == null || !access.canSee(quiz)) continue;
            try {
                access.service().requireCanTake(quiz, access.accessOf(quiz), false);
                return shapeWith(q, views.quiz(quiz));
            } catch (ApiException e) {
                if (blocked == null) blocked = e;
            }
        }
        if (blocked != null) throw blocked;
        throw new NotFoundException("Question", quesId);
    }

    @Override
    public QuestionResponse updateQuestion(Long quesId, LegacyQuestionRequest changes) {
        QuizActor actor = actors.platform();
        Question existing = questionRepository.findByQuesIdAndOwnerOrganisationId(quesId, actor.organisationId())
                .orElseThrow(() -> new NotFoundException("Question", quesId));
        if (existing.getStatus() != QuestionStatus.ACTIVE || (existing.getType() != QuestionType.SINGLE_CHOICE && existing.getType() != QuestionType.TRUE_FALSE)
                || existing.getOptions().size() > 4) {
            throw new ApiException(HttpStatus.CONFLICT, "REQUIRES_QUESTION_EDITOR", "This question needs the new question editor");
        }
        QuestionRules.Draft d = QuestionRules.require(draftOf(changes, existing));
        bank.apply(existing, d);
        existing.setImage(changes.image());
        Quiz quiz = null;
        if (changes.quiz() != null && changes.quiz().quizId() != null) {
            quiz = resolveQuiz(changes.quiz());
            moveTo(existing, quiz);
        }
        questionRepository.save(existing);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUESTION_UPDATED, "QUESTION", quesId, "legacy");
        if (quiz == null) {
            List<QuizQuestion> ls = links.findByQuestionIdIn(List.of(quesId));
            if (!ls.isEmpty()) quiz = quizRepository.findById(ls.get(0).getQuizId()).orElse(null);
        }
        return QuestionResponse.forAdmin(existing, quiz == null ? null : views.quiz(quiz));
    }

    /** A legacy question belongs to one quiz: moving it replaces its place (it keeps its place when the quiz is the same). */
    private void moveTo(Question q, Quiz target) {
        List<QuizQuestion> ls = links.findByQuestionIdIn(List.of(q.getQuesId()));
        if (ls.stream().anyMatch(l -> l.getQuizId().equals(target.getQuizId()))) {
            links.deleteAll(ls.stream().filter(l -> !l.getQuizId().equals(target.getQuizId())).toList());
            return;
        }
        links.deleteAll(ls);
        links.save(new QuizQuestion(target.getQuizId(), q.getQuesId(), links.maxPosition(target.getQuizId()) + 1, null));
    }

    @Override
    public void deleteQuestion(Long questionId) {
        QuizActor actor = actors.platform();
        Question question = questionRepository.findByQuesIdAndOwnerOrganisationId(questionId, actor.organisationId())
                .orElseThrow(() -> new NotFoundException("Question", questionId));
        questionRepository.delete(question);
        audit.record(actor.author(), actor.organisationId(), AuditAction.QUESTION_DELETED, "QUESTION", questionId, "legacy");
    }

    @Override
    @Transactional(readOnly = true)
    public List<QuestionResponse> getQuestionsByQuiz(Long quizId) {
        // This is the start of an exam for a student: window, attempt limit and exam-engine checks apply (staff are exempt).
        if (quizId == null || quizId <= 0) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION", "quizId is required");
        Quiz quiz = quizRepository.findById(quizId).orElse(null);
        access.require(quiz, quizId);
        access.service().requireVerifiedToStart(access.accessOf(quiz));
        access.service().requireCanTake(quiz, access.accessOf(quiz), false);
        LegacyQuizView view = views.quiz(quiz);
        List<QuizQuestion> ls = links.findByQuizIdOrderByPositionAscQuestionIdAsc(quizId);
        Map<Long, Question> byId = questionRepository.findAllById(ls.stream().map(QuizQuestion::getQuestionId).toList()).stream()
                .collect(Collectors.toMap(Question::getQuesId, Function.identity()));
        List<QuestionResponse> out = new ArrayList<>();
        for (QuizQuestion l : ls) {
            Question q = byId.get(l.getQuestionId());
            if (q != null && LegacyShapes.compatible(q)) out.add(shapeWith(q, view, l.getMarksOverride()));
        }
        return out;
    }

    // ---------------------------------------------------------------- helpers

    private List<Quiz> visibleQuizzes() {
        long platform = access.platformId();
        List<Quiz> all = quizRepository.findByOwnerOrganisationIdOrderByQuizId(platform);
        return access.isAdmin() ? all : all.stream().filter(access::canSee).filter(access::listable).toList();
    }

    /** Admins get the answer, everyone else the question without it. */
    private QuestionResponse shapeWith(Question q, LegacyQuizView quiz) {
        return shapeWith(q, quiz, null);
    }

    private QuestionResponse shapeWith(Question q, LegacyQuizView quiz, java.math.BigDecimal marks) {
        return access.isAdmin() ? QuestionResponse.forAdmin(q, quiz, marks) : QuestionResponse.forStudent(q, quiz, marks);
    }
}
