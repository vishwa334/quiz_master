package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AttemptAnswer;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.QuizResult;
import com.project.quizmasterbackend.models.SubmitReason;
import com.project.quizmasterbackend.repository.AttemptAnswerRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.QuizResultRepository;
import com.project.quizmasterbackend.support.AttemptScorer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The moves of the attempt state machine that involve marking: submitting (marks every objective answer from the frozen
 * snapshot, then EVALUATED when no written answer waits for an evaluator, then PUBLISHED when the quiz does not hold results),
 * re-marking after an evaluator awarded marks, and publishing (which also records the result in the old results table so
 * the old endpoints and the popularity counts keep seeing every published result). The caller holds the attempt's row lock.
 */
@Component
public class AttemptFinalizer {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final AttemptAnswerRepository answers;
    private final AttemptJdbc jdbc;
    private final QuizRepository quizzes;
    private final QuizResultRepository results;

    public AttemptFinalizer(AttemptAnswerRepository answers, AttemptJdbc jdbc, QuizRepository quizzes, QuizResultRepository results) {
        this.answers = answers;
        this.jdbc = jdbc;
        this.quizzes = quizzes;
        this.results = results;
    }

    /** IN_PROGRESS to SUBMITTED, and on to EVALUATED / PUBLISHED when nothing is left for a person to do. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void submit(QuizAttempt a, SubmitReason reason, Instant now) {
        Quiz quiz = quizzes.findById(a.getQuizId()).orElseThrow(() -> new NotFoundException("Quiz", a.getQuizId()));
        jdbc.ensureRows(a.getId(), a.getSnapshot().questions().stream().map(ExamSnapshot.Q::id).toList());
        List<AttemptAnswer> rows = answers.findByAttemptId(a.getId());
        AttemptScorer.Result r = AttemptScorer.score(a.getSnapshot(), given(rows), Map.of());
        Map<Long, AttemptScorer.Marked> marked = new HashMap<>();
        r.questions().forEach(m -> marked.put(m.questionId(), m));
        for (AttemptAnswer row : rows) {
            AttemptScorer.Marked m = marked.get(row.getQuestionId());
            if (m == null) continue;
            row.setAutoMarks(m.autoMarks());
            row.setCorrect(m.correct());
        }
        apply(a, r);
        a.setSubmittedAt(now);
        a.setSubmitReason(reason);
        Instant end = now.isBefore(a.getDeadlineAt()) ? now : a.getDeadlineAt();
        a.setTimeTakenSeconds((int) Math.max(0, Duration.between(a.getStartedAt(), end).toSeconds()));
        a.moveTo(AttemptStatus.SUBMITTED);
        if (r.pending() == 0) {
            a.moveTo(AttemptStatus.EVALUATED);
            a.setEvaluatedAt(now);
            if (!quiz.isHoldResults()) publish(a, quiz, null, now);
        }
    }

    /** Marks again after an evaluator awarded marks: updates the totals and moves SUBMITTED to EVALUATED once nothing is pending. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recompute(QuizAttempt a, Instant now) {
        List<AttemptAnswer> rows = answers.findByAttemptId(a.getId());
        Map<Long, BigDecimal> awarded = new HashMap<>();
        for (AttemptAnswer row : rows) if (row.getAwardedMarks() != null) awarded.put(row.getQuestionId(), row.getAwardedMarks());
        AttemptScorer.Result r = AttemptScorer.score(a.getSnapshot(), given(rows), awarded);
        apply(a, r);
        if (a.getStatus() == AttemptStatus.SUBMITTED && r.pending() == 0) {
            a.moveTo(AttemptStatus.EVALUATED);
            a.setEvaluatedAt(now);
        }
    }

    /** EVALUATED to PUBLISHED, recording the result in the old results table (once). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(QuizAttempt a, Quiz quiz, Long publishedBy, Instant now) {
        a.moveTo(AttemptStatus.PUBLISHED);
        a.setPublishedAt(now);
        a.setPublishedBy(publishedBy);
        if (a.getLegacyResultId() == null) {
            QuizResult row = new QuizResult();
            row.setUserId(a.getUserId());
            row.setQuiz(quiz);
            row.setTotalObtainedMarks(a.getScore() == null ? 0f : a.getScore().floatValue());
            Instant at = a.getSubmittedAt() == null ? now : a.getSubmittedAt();
            ZonedDateTime local = at.atZone(IST);
            row.setAttemptDatetime(local.toLocalDate() + " " + local.toLocalTime().toString().substring(0, 8));
            row.setAttemptedAt(at);
            a.setLegacyResultId(results.save(row).getQuizResId());
        }
    }

    private static Map<Long, AttemptScorer.Given> given(List<AttemptAnswer> rows) {
        Map<Long, AttemptScorer.Given> out = new HashMap<>();
        for (AttemptAnswer row : rows) out.put(row.getQuestionId(), new AttemptScorer.Given(row.getSelectedOptionIds(), row.getTextAnswer()));
        return out;
    }

    private static void apply(QuizAttempt a, AttemptScorer.Result r) {
        a.setScore(r.score());
        a.setMaxScore(r.maxScore());
        a.setCorrectCount(r.correct());
        a.setIncorrectCount(r.incorrect());
        a.setAttemptedCount(r.attempted());
        a.setUnattemptedCount(r.unattempted());
        a.setPendingCount(r.pending());
        a.setPassed(r.passed());
    }
}
