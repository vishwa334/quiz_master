package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.support.AttemptScorer.Given;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The marking rules of the exam engine, one rule per test: pure, no database, BigDecimal with scale 2. */
class AttemptScorerTest {

    static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    /** Options 1..n with the given ids marked correct. */
    static ExamSnapshot.Q choice(long id, QuestionType type, String marks, String negative, int options, long... correct) {
        List<ExamSnapshot.Opt> opts = new java.util.ArrayList<>();
        for (int i = 1; i <= options; i++) {
            long optId = id * 10 + i;
            boolean right = false;
            for (long c : correct) if (c == optId) right = true;
            opts.add(new ExamSnapshot.Opt(optId, i, "Option " + i, right));
        }
        return new ExamSnapshot.Q(id, type, "Question " + id, null, d(marks), d(negative), null, opts, List.of());
    }

    static ExamSnapshot.Q text(long id, QuestionType type, String marks, String negative, ExamSnapshot.Accepted... accepted) {
        return new ExamSnapshot.Q(id, type, "Question " + id, null, d(marks), d(negative), null, List.of(), List.of(accepted));
    }

    static ExamSnapshot exam(boolean negativeMarking, String passMarks, ExamSnapshot.Q... questions) {
        return new ExamSnapshot(negativeMarking, passMarks == null ? null : d(passMarks), List.of(questions));
    }

    static Given picked(long... ids) {
        return new Given(java.util.Arrays.stream(ids).boxed().toList(), null);
    }

    static Given typed(String text) {
        return new Given(List.of(), text);
    }

    @Test
    void singleChoiceRightWrongBlank() {
        ExamSnapshot s = exam(true, null, choice(1, QuestionType.SINGLE_CHOICE, "4", "1", 3, 12));
        assertThat(AttemptScorer.score(s, Map.of(1L, picked(12)), Map.of()).score()).isEqualByComparingTo("4.00");
        AttemptScorer.Result wrong = AttemptScorer.score(s, Map.of(1L, picked(11)), Map.of());
        assertThat(wrong.score()).isEqualByComparingTo("0.00"); // -1 floored at 0
        assertThat(wrong.questions().get(0).autoMarks()).isEqualByComparingTo("-1.00");
        assertThat(wrong.incorrect()).isEqualTo(1);
        AttemptScorer.Result blank = AttemptScorer.score(s, Map.of(), Map.of());
        assertThat(blank.questions().get(0).autoMarks()).isEqualByComparingTo("0.00");
        assertThat(blank.unattempted()).isEqualTo(1);
        assertThat(blank.attempted()).isZero();
        assertThat(AttemptScorer.score(s, Map.of(1L, picked()), Map.of()).unattempted()).isEqualTo(1);
    }

    @Test
    void negativeMarksOnlyApplyWhenTheQuizHasNegativeMarking() {
        ExamSnapshot off = exam(false, null, choice(1, QuestionType.SINGLE_CHOICE, "4", "1", 3, 12), choice(2, QuestionType.SINGLE_CHOICE, "4", "1", 3, 22));
        AttemptScorer.Result r = AttemptScorer.score(off, Map.of(1L, picked(12), 2L, picked(21)), Map.of());
        assertThat(r.score()).isEqualByComparingTo("4.00");
        assertThat(r.questions().get(1).autoMarks()).isEqualByComparingTo("0.00");
        ExamSnapshot on = exam(true, null, choice(1, QuestionType.SINGLE_CHOICE, "4", "1.5", 3, 12), choice(2, QuestionType.SINGLE_CHOICE, "4", "1.5", 3, 22));
        AttemptScorer.Result r2 = AttemptScorer.score(on, Map.of(1L, picked(12), 2L, picked(21)), Map.of());
        assertThat(r2.score()).isEqualByComparingTo("2.50");
        assertThat(r2.questions().get(1).autoMarks()).isEqualByComparingTo("-1.50");
    }

    @Test
    void trueFalseWorksLikeSingleChoice() {
        ExamSnapshot s = exam(true, null, choice(1, QuestionType.TRUE_FALSE, "2", "0.5", 2, 11));
        assertThat(AttemptScorer.score(s, Map.of(1L, picked(11)), Map.of()).correct()).isEqualTo(1);
        assertThat(AttemptScorer.score(s, Map.of(1L, picked(12)), Map.of()).questions().get(0).autoMarks()).isEqualByComparingTo("-0.50");
    }

    @Test
    void singleChoiceWithTwoOptionsSelectedIsWrongEvenIfOneIsRight() {
        ExamSnapshot s = exam(false, null, choice(1, QuestionType.SINGLE_CHOICE, "4", "1", 3, 12));
        AttemptScorer.Result r = AttemptScorer.score(s, Map.of(1L, picked(12, 11)), Map.of());
        assertThat(r.correct()).isZero();
        assertThat(r.incorrect()).isEqualTo(1);
    }

    @Test
    void multipleChoiceIsAllOrNothing() {
        ExamSnapshot s = exam(true, null, choice(1, QuestionType.MULTIPLE_CHOICE, "6", "2", 4, 11, 13));
        assertThat(AttemptScorer.score(s, Map.of(1L, picked(13, 11)), Map.of()).questions().get(0).autoMarks()).isEqualByComparingTo("6.00"); // order does not matter
        for (long[] partial : new long[][]{{11}, {11, 12}, {11, 13, 14}, {12}, {14}}) {
            AttemptScorer.Marked m = AttemptScorer.score(s, Map.of(1L, picked(partial)), Map.of()).questions().get(0);
            assertThat(m.autoMarks()).as("selection %s", java.util.Arrays.toString(partial)).isEqualByComparingTo("-2.00");
            assertThat(m.correct()).isFalse();
        }
        assertThat(AttemptScorer.score(s, Map.of(), Map.of()).questions().get(0).autoMarks()).isEqualByComparingTo("0.00");
    }

    @Test
    void multipleChoiceWithoutNegativeMarkingNeverGoesBelowZeroForTheQuestion() {
        ExamSnapshot s = exam(false, null, choice(1, QuestionType.MULTIPLE_CHOICE, "6", "2", 4, 11, 13));
        assertThat(AttemptScorer.score(s, Map.of(1L, picked(11)), Map.of()).questions().get(0).autoMarks()).isEqualByComparingTo("0.00");
    }

    @Test
    void shortAnswerIgnoresCaseAndExtraSpacesUnlessTheAcceptedAnswerIsCaseSensitive() {
        ExamSnapshot s = exam(true, null, text(1, QuestionType.SHORT_ANSWER, "3", "1",
                new ExamSnapshot.Accepted("New Delhi", false), new ExamSnapshot.Accepted("DELHI", true)));
        for (String ok : new String[]{"new delhi", "  NEW   DELHI ", "New\tDelhi", "DELHI"}) {
            assertThat(AttemptScorer.score(s, Map.of(1L, typed(ok)), Map.of()).questions().get(0).autoMarks()).as(ok).isEqualByComparingTo("3.00");
        }
        for (String bad : new String[]{"delhi", "Delhi", "NewDelhi", "Mumbai"}) {
            assertThat(AttemptScorer.score(s, Map.of(1L, typed(bad)), Map.of()).questions().get(0).autoMarks()).as(bad).isEqualByComparingTo("-1.00");
        }
        assertThat(AttemptScorer.score(s, Map.of(1L, typed("   ")), Map.of()).questions().get(0).autoMarks()).isEqualByComparingTo("0.00");
        assertThat(AttemptScorer.score(s, Map.of(1L, typed("   ")), Map.of()).unattempted()).isEqualTo(1);
    }

    @Test
    void descriptiveIsPendingUntilAnEvaluatorAwardsMarks() {
        ExamSnapshot s = exam(true, "5", text(1, QuestionType.DESCRIPTIVE, "10", "0"), choice(2, QuestionType.SINGLE_CHOICE, "4", "1", 2, 21));
        Map<Long, Given> given = Map.of(1L, typed("my essay"), 2L, picked(21));
        AttemptScorer.Result waiting = AttemptScorer.score(s, given, Map.of());
        assertThat(waiting.pending()).isEqualTo(1);
        assertThat(waiting.questions().get(0).autoMarks()).isNull();
        assertThat(waiting.questions().get(0).pending()).isTrue();
        assertThat(waiting.score()).isEqualByComparingTo("4.00"); // marks so far
        assertThat(waiting.passed()).isNull();                    // not known while something is pending
        AttemptScorer.Result marked = AttemptScorer.score(s, given, Map.of(1L, d("7.5")));
        assertThat(marked.pending()).isZero();
        assertThat(marked.score()).isEqualByComparingTo("11.50");
        assertThat(marked.passed()).isTrue();
        // an awarded value is held between 0 and the question's marks
        assertThat(AttemptScorer.score(s, given, Map.of(1L, d("99"))).score()).isEqualByComparingTo("14.00");
        assertThat(AttemptScorer.score(s, given, Map.of(1L, d("-3"))).score()).isEqualByComparingTo("4.00");
    }

    @Test
    void aBlankDescriptiveAnswerScoresZeroAndIsNotPending() {
        ExamSnapshot s = exam(false, null, text(1, QuestionType.DESCRIPTIVE, "10", "0"));
        AttemptScorer.Result r = AttemptScorer.score(s, Map.of(1L, typed("  ")), Map.of());
        assertThat(r.pending()).isZero();
        assertThat(r.unattempted()).isEqualTo(1);
        assertThat(r.questions().get(0).autoMarks()).isEqualByComparingTo("0.00");
    }

    @Test
    void totalsAreFlooredAtZeroAndPassMarksAreComparedAfterwards() {
        ExamSnapshot s = exam(true, "1", choice(1, QuestionType.SINGLE_CHOICE, "4", "2", 2, 11), choice(2, QuestionType.SINGLE_CHOICE, "4", "2", 2, 21),
                choice(3, QuestionType.SINGLE_CHOICE, "4", "2", 2, 31));
        AttemptScorer.Result r = AttemptScorer.score(s, Map.of(1L, picked(12), 2L, picked(22), 3L, picked(32)), Map.of());
        assertThat(r.score()).isEqualByComparingTo("0.00");
        assertThat(r.passed()).isFalse();
        assertThat(r.maxScore()).isEqualByComparingTo("12.00");
        assertThat(AttemptScorer.score(s, Map.of(1L, picked(11), 2L, picked(22), 3L, picked(32)), Map.of()).score()).isEqualByComparingTo("0.00"); // 4 - 2 - 2
        assertThat(AttemptScorer.score(s, Map.of(1L, picked(11), 2L, picked(21), 3L, picked(32)), Map.of()).score()).isEqualByComparingTo("6.00");
    }

    @Test
    void noPassMarksMeansPassedIsUnknown() {
        ExamSnapshot s = exam(false, null, choice(1, QuestionType.SINGLE_CHOICE, "4", "0", 2, 11));
        assertThat(AttemptScorer.score(s, Map.of(1L, picked(11)), Map.of()).passed()).isNull();
    }

    @Test
    void marksKeepTwoDecimalsExactlyWithoutFloatingPointDrift() {
        ExamSnapshot s = exam(false, "0.3", choice(1, QuestionType.SINGLE_CHOICE, "0.1", "0", 2, 11), choice(2, QuestionType.SINGLE_CHOICE, "0.2", "0", 2, 21));
        AttemptScorer.Result r = AttemptScorer.score(s, Map.of(1L, picked(11), 2L, picked(21)), Map.of());
        assertThat(r.score()).isEqualTo(new BigDecimal("0.30"));
        assertThat(r.score().scale()).isEqualTo(2);
        assertThat(r.passed()).isTrue();
        ExamSnapshot big = exam(false, null, choice(1, QuestionType.SINGLE_CHOICE, "33.33", "0", 2, 11), choice(2, QuestionType.SINGLE_CHOICE, "33.33", "0", 2, 21),
                choice(3, QuestionType.SINGLE_CHOICE, "33.34", "0", 2, 31));
        assertThat(AttemptScorer.score(big, Map.of(1L, picked(11), 2L, picked(21), 3L, picked(31)), Map.of()).score()).isEqualTo(new BigDecimal("100.00"));
    }

    @Test
    void countsAddUpAndUnknownAnswersAreIgnored() {
        ExamSnapshot s = exam(true, null, choice(1, QuestionType.SINGLE_CHOICE, "4", "1", 2, 11), choice(2, QuestionType.SINGLE_CHOICE, "4", "1", 2, 21),
                choice(3, QuestionType.SINGLE_CHOICE, "4", "1", 2, 31), text(4, QuestionType.DESCRIPTIVE, "5", "0"));
        AttemptScorer.Result r = AttemptScorer.score(s, Map.of(1L, picked(11), 2L, picked(22), 99L, picked(1), 4L, typed("x")), Map.of());
        assertThat(r.correct()).isEqualTo(1);
        assertThat(r.incorrect()).isEqualTo(1);
        assertThat(r.attempted()).isEqualTo(3);
        assertThat(r.unattempted()).isEqualTo(1);
        assertThat(r.pending()).isEqualTo(1);
        assertThat(r.attempted() + r.unattempted()).isEqualTo(s.questions().size());
    }
}
