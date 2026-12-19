package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.dto.ReviewView;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AttemptAnswer;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.ReviewMode;
import com.project.quizmasterbackend.repository.AttemptAnswerRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The student's review of a published attempt, according to the quiz's review mode. Only the student's own attempt, only once it is
 * PUBLISHED (an unpublished or someone else's attempt reveals nothing: 409 / 404). Built from the attempt's frozen snapshot and the
 * student's own saved answers, so later edits of the question bank change nothing here.
 */
@Service
public class ReviewService {

    private final QuizAttemptRepository attempts;
    private final QuizRepository quizzes;
    private final AttemptAnswerRepository answers;
    private final TenantLookup lookup;

    public ReviewService(QuizAttemptRepository attempts, QuizRepository quizzes, AttemptAnswerRepository answers, TenantLookup lookup) {
        this.attempts = attempts;
        this.quizzes = quizzes;
        this.answers = answers;
        this.lookup = lookup;
    }

    @Transactional(readOnly = true)
    public ReviewView review(long attemptId) {
        long me = lookup.context().userId();
        QuizAttempt a = attempts.findById(attemptId).filter(x -> x.getUserId() == me).orElseThrow(() -> new NotFoundException("Attempt", attemptId));
        if (a.getStatus() != AttemptStatus.PUBLISHED) {
            throw new ApiException(HttpStatus.CONFLICT, "RESULT_NOT_PUBLISHED", "Your result has not been published yet.");
        }
        Quiz quiz = quizzes.findById(a.getQuizId()).orElseThrow(() -> new NotFoundException("Quiz", a.getQuizId()));
        ReviewMode mode = quiz.getReviewMode();
        if (!mode.allowsReview()) {
            throw new ApiException(HttpStatus.CONFLICT, "REVIEW_NOT_AVAILABLE", "The answers of this quiz are not available for review.");
        }
        Map<Long, AttemptAnswer> saved = new HashMap<>();
        answers.findByAttemptId(a.getId()).forEach(r -> saved.put(r.getQuestionId(), r));
        Map<Long, ExamSnapshot.Q> byId = new HashMap<>();
        a.getSnapshot().questions().forEach(q -> byId.put(q.id(), q));
        List<ReviewView.Question> out = new ArrayList<>();
        int position = 1;
        for (ExamSnapshot.Q q : ordered(a)) {
            out.add(question(a, q, saved.get(q.id()), mode, position++));
        }
        return new ReviewView(a.getId(), quiz.getTitle(), mode, a.getScore(), a.getMaxScore(), out);
    }

    /** The questions in the order this student saw them (the snapshot's order for any question missing from it). */
    private static List<ExamSnapshot.Q> ordered(QuizAttempt a) {
        Map<Long, ExamSnapshot.Q> byId = new HashMap<>();
        a.getSnapshot().questions().forEach(q -> byId.put(q.id(), q));
        List<ExamSnapshot.Q> out = new ArrayList<>();
        for (Long id : a.getQuestionOrder()) {
            ExamSnapshot.Q q = byId.remove(id);
            if (q != null) out.add(q);
        }
        for (ExamSnapshot.Q q : a.getSnapshot().questions()) if (byId.containsKey(q.id())) out.add(q);
        return out;
    }

    private static ReviewView.Question question(QuizAttempt a, ExamSnapshot.Q q, AttemptAnswer s, ReviewMode mode, int position) {
        boolean full = mode.showsCorrectAnswers();
        List<Long> selected = s == null ? List.of() : s.getSelectedOptionIds();
        List<ReviewView.Option> options = new ArrayList<>();
        for (ExamSnapshot.Opt o : orderedOptions(a, q)) {
            options.add(new ReviewView.Option(o.id(), o.text(), selected.contains(o.id()), full ? o.correct() : null));
        }
        String text = s == null || s.getTextAnswer() == null || s.getTextAnswer().isBlank() ? null : s.getTextAnswer();
        boolean answered = !selected.isEmpty() || text != null;
        BigDecimal marks = s == null ? null : s.getAwardedMarks() != null ? s.getAwardedMarks() : s.getAutoMarks();
        return new ReviewView.Question(q.id(), position, q.type(), q.text(), q.imageKey() == null ? null : MediaView.URL_PREFIX + q.imageKey(),
                q.marks(), marks, answered, options, text, s == null ? null : s.getEvaluatorComment(),
                full && s != null ? s.getCorrect() : null,
                full && !q.acceptedAnswers().isEmpty() ? q.acceptedAnswers().stream().map(ExamSnapshot.Accepted::answer).toList() : null,
                full ? q.explanation() : null);
    }

    private static List<ExamSnapshot.Opt> orderedOptions(QuizAttempt a, ExamSnapshot.Q q) {
        List<Long> order = a.getOptionOrder().get(String.valueOf(q.id()));
        if (order == null) return q.options();
        Map<Long, ExamSnapshot.Opt> byId = new HashMap<>();
        q.options().forEach(o -> byId.put(o.id(), o));
        List<ExamSnapshot.Opt> out = new ArrayList<>();
        for (Long id : order) {
            ExamSnapshot.Opt o = byId.get(id);
            if (o != null) out.add(o);
        }
        return out.size() == q.options().size() ? out : q.options();
    }
}
