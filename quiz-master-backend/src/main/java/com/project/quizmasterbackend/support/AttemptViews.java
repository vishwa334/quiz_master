package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.dto.AttemptResult;
import com.project.quizmasterbackend.dto.AttemptSummaryView;
import com.project.quizmasterbackend.dto.AttemptView;
import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.models.AttemptAnswer;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds what a student may see of an attempt (pure). Nothing that reveals an answer is ever copied from the snapshot: no
 * correct flags, no accepted answers, no explanations. The result appears only when the attempt is PUBLISHED.
 */
public final class AttemptViews {

    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String AWAITING_EVALUATION = "AWAITING_EVALUATION";
    public static final String RESULTS_HELD = "RESULTS_HELD";
    public static final String PUBLISHED = "PUBLISHED";

    private AttemptViews() {
    }

    public static String resultState(AttemptStatus status) {
        return switch (status) {
            case IN_PROGRESS -> IN_PROGRESS;
            case SUBMITTED -> AWAITING_EVALUATION;
            case EVALUATED -> RESULTS_HELD;
            case PUBLISHED -> PUBLISHED;
        };
    }

    public static String resultMessage(AttemptStatus status) {
        return switch (status) {
            case SUBMITTED -> "Awaiting evaluation";
            case EVALUATED -> "Results held";
            default -> null;
        };
    }

    /** The result of a PUBLISHED attempt, else null. */
    public static AttemptResult result(QuizAttempt a) {
        if (a.getStatus() != AttemptStatus.PUBLISHED) return null;
        return new AttemptResult(a.getScore(), a.getMaxScore(), a.getPassed(), a.getCorrectCount(), a.getIncorrectCount(),
                a.getAttemptedCount(), a.getUnattemptedCount(), a.getTimeTakenSeconds());
    }

    public static AttemptSummaryView summary(QuizAttempt a, Quiz quiz) {
        return summary(a, quiz, null);
    }

    /** With the id of the live certificate of this attempt (null = none). Percentage, grade and code only exist once PUBLISHED. */
    public static AttemptSummaryView summary(QuizAttempt a, Quiz quiz, Long certificateId) {
        boolean published = a.getStatus() == AttemptStatus.PUBLISHED;
        boolean grades = quiz == null || quiz.isShowGrades();
        return new AttemptSummaryView(a.getId(), a.getQuizId(), quiz == null ? null : quiz.getTitle(), quiz == null ? null : quiz.getSlug(),
                a.getAttemptNo(), a.getStatus(), resultState(a.getStatus()), resultMessage(a.getStatus()), a.getStartedAt(),
                a.getSubmittedAt(), a.getDeadlineAt(), result(a), published ? a.getPercentage() : null,
                published && grades ? a.getGrade() : null, published ? a.getVerificationCode() : null, published ? certificateId : null);
    }

    /** The student's own view; questions (in this attempt's order) only while IN_PROGRESS. */
    public static AttemptView student(QuizAttempt a, Quiz quiz, List<AttemptAnswer> answers, boolean resumed, Instant now) {
        List<AttemptView.Question> questions = a.running() ? questions(a, answers) : List.of();
        return new AttemptView(a.getId(), a.getQuizId(), quiz.getTitle(), quiz.getInstructions(), a.getAttemptNo(), a.getStatus(),
                resultState(a.getStatus()), resultMessage(a.getStatus()), a.getStartedAt(), a.getDeadlineAt(), a.getSubmittedAt(), now,
                quiz.getDurationMinutes(), a.getSnapshot().negativeMarking(), resumed, questions, result(a));
    }

    private static List<AttemptView.Question> questions(QuizAttempt a, List<AttemptAnswer> answers) {
        Map<Long, ExamSnapshot.Q> byId = new HashMap<>();
        a.getSnapshot().questions().forEach(q -> byId.put(q.id(), q));
        Map<Long, AttemptAnswer> saved = new HashMap<>();
        answers.forEach(x -> saved.put(x.getQuestionId(), x));
        boolean negative = a.getSnapshot().negativeMarking();
        List<AttemptView.Question> out = new ArrayList<>();
        int position = 1;
        for (Long qid : a.getQuestionOrder()) {
            ExamSnapshot.Q q = byId.get(qid);
            if (q == null) continue;
            AttemptAnswer s = saved.get(qid);
            out.add(new AttemptView.Question(q.id(), q.type(), q.text(), q.imageKey() == null ? null : MediaView.URL_PREFIX + q.imageKey(),
                    q.marks(), negative ? q.negativeMarks() : BigDecimal.ZERO, position++, options(a, q),
                    s == null ? null : new AttemptView.Saved(s.getSelectedOptionIds(), s.getTextAnswer(), s.isMarkedForReview(), s.isVisited())));
        }
        return out;
    }

    /** The options of a question in this attempt's order (shuffled per student when the quiz shuffles options); text only. */
    private static List<AttemptView.Option> options(QuizAttempt a, ExamSnapshot.Q q) {
        Map<Long, ExamSnapshot.Opt> byId = new HashMap<>();
        q.options().forEach(o -> byId.put(o.id(), o));
        List<Long> order = a.getOptionOrder().get(String.valueOf(q.id()));
        List<AttemptView.Option> out = new ArrayList<>();
        if (order != null) {
            for (Long id : order) {
                ExamSnapshot.Opt o = byId.get(id);
                if (o != null) out.add(new AttemptView.Option(o.id(), o.text()));
            }
            if (out.size() == q.options().size()) return out;
            out.clear();
        }
        q.options().forEach(o -> out.add(new AttemptView.Option(o.id(), o.text())));
        return out;
    }
}
