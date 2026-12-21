package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.QuestionType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Marks one attempt from its frozen question snapshot (pure: no database, no clock). All arithmetic is BigDecimal with scale 2.
 * <ul>
 * <li>SINGLE_CHOICE / TRUE_FALSE: the one correct option gives the marks; any other answer gives minus the negative marks
 * (only when the quiz has negative marking); blank gives 0.</li>
 * <li>MULTIPLE_CHOICE: all or nothing. Exactly the set of correct options gives the marks; any other non-empty choice
 * (a missing one, an extra one, a wrong one) gives minus the negative marks; blank gives 0.</li>
 * <li>SHORT_ANSWER: the text, trimmed and with runs of spaces collapsed, must equal one accepted answer (ignoring upper/lower
 * case unless that accepted answer is case sensitive); otherwise minus the negative marks; blank gives 0.</li>
 * <li>DESCRIPTIVE: no automatic marks. A written answer is "pending" until an evaluator awards 0 to the question's marks; a blank one scores 0.</li>
 * </ul>
 * marks come from the snapshot (the quiz's override already applied). The total never goes below 0. passed is only known
 * (not null) when nothing is pending and the quiz has pass marks.
 */
public final class AttemptScorer {

    private AttemptScorer() {
    }

    /** What the student gave for one question: the chosen option ids and/or text (either may be null or empty = blank). */
    public record Given(List<Long> selectedOptionIds, String text) {
        public boolean blank() {
            return (selectedOptionIds == null || selectedOptionIds.isEmpty()) && (text == null || text.isBlank());
        }
    }

    /**
     * Marks of one question. autoMarks is null for a descriptive question (an evaluator marks it); correct is null when the
     * answer is blank or descriptive. attempted: the student gave an answer. pending: a written answer waiting for an evaluator.
     */
    public record Marked(long questionId, BigDecimal autoMarks, Boolean correct, boolean attempted, boolean pending) {
    }

    public record Result(BigDecimal score, BigDecimal maxScore, int correct, int incorrect, int attempted, int unattempted,
                         int pending, Boolean passed, List<Marked> questions) {
    }

    public static BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * @param answers  by question id; a missing entry is a blank answer
     * @param awarded  marks an evaluator gave to descriptive questions, by question id (a missing entry = not marked yet)
     */
    public static Result score(ExamSnapshot snapshot, Map<Long, Given> answers, Map<Long, BigDecimal> awarded) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal max = BigDecimal.ZERO;
        int correct = 0, incorrect = 0, attempted = 0, unattempted = 0, pending = 0;
        List<Marked> marked = new ArrayList<>(snapshot.questions().size());
        for (ExamSnapshot.Q q : snapshot.questions()) {
            max = max.add(scale(q.marks()));
            Marked m = markOne(q, snapshot.negativeMarking(), answers == null ? null : answers.get(q.id()));
            marked.add(m);
            if (m.attempted()) attempted++;
            else unattempted++;
            if (q.type() == QuestionType.DESCRIPTIVE) {
                BigDecimal given = awarded == null ? null : awarded.get(q.id());
                if (m.pending()) {
                    if (given == null) pending++;
                    else total = total.add(clamp(given, q.marks()));
                }
                continue;
            }
            total = total.add(m.autoMarks());
            if (Boolean.TRUE.equals(m.correct())) correct++;
            else if (Boolean.FALSE.equals(m.correct())) incorrect++;
        }
        BigDecimal score = scale(total.signum() < 0 ? BigDecimal.ZERO : total);
        Boolean passed = pending == 0 && snapshot.passMarks() != null ? score.compareTo(snapshot.passMarks()) >= 0 : null;
        return new Result(score, scale(max), correct, incorrect, attempted, unattempted, pending, passed, marked);
    }

    /** Marks one question; given may be null (blank). */
    public static Marked markOne(ExamSnapshot.Q q, boolean negativeMarking, Given given) {
        boolean blank = given == null || given.blank();
        if (q.type() == QuestionType.DESCRIPTIVE) {
            return new Marked(q.id(), blank ? scale(BigDecimal.ZERO) : null, null, !blank, !blank);
        }
        if (blank) return new Marked(q.id(), scale(BigDecimal.ZERO), null, false, false);
        boolean right = q.type() == QuestionType.SHORT_ANSWER ? shortAnswerRight(q, given.text()) : optionsRight(q, given.selectedOptionIds());
        BigDecimal wrongMarks = negativeMarking && q.negativeMarks() != null ? scale(q.negativeMarks()).negate() : scale(BigDecimal.ZERO);
        return new Marked(q.id(), right ? scale(q.marks()) : wrongMarks, right, true, false);
    }

    private static boolean optionsRight(ExamSnapshot.Q q, List<Long> selected) {
        if (selected == null || selected.isEmpty()) return false;
        Set<Long> chosen = new HashSet<>(selected);
        Set<Long> correct = q.options().stream().filter(ExamSnapshot.Opt::correct).map(ExamSnapshot.Opt::id).collect(Collectors.toSet());
        if (correct.isEmpty()) return false;
        if (q.type() != QuestionType.MULTIPLE_CHOICE && selected.size() != 1) return false;
        return chosen.equals(correct);
    }

    private static boolean shortAnswerRight(ExamSnapshot.Q q, String text) {
        if (text == null) return false;
        String given = normalise(text);
        for (ExamSnapshot.Accepted a : q.acceptedAnswers()) {
            String wanted = normalise(a.answer());
            if (a.caseSensitive() ? wanted.equals(given) : wanted.toLowerCase(Locale.ROOT).equals(given.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    /** Trimmed, with every run of white space reduced to one space. */
    public static String normalise(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ");
    }

    private static BigDecimal clamp(BigDecimal value, BigDecimal marks) {
        BigDecimal v = scale(value);
        if (v.signum() < 0) return scale(BigDecimal.ZERO);
        return v.compareTo(scale(marks)) > 0 ? scale(marks) : v;
    }
}
