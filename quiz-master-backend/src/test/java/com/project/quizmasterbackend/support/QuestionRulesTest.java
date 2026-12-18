package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.support.QuestionRules.Answer;
import com.project.quizmasterbackend.support.QuestionRules.Draft;
import com.project.quizmasterbackend.support.QuestionRules.Option;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuestionRulesTest {

    static Draft draft(QuestionType type, String content, List<Option> options, List<Answer> answers) {
        return new Draft(type, content, null, null, null, null, null, options, answers);
    }

    static Option o(String text, boolean correct) {
        return new Option(text, correct);
    }

    @Test
    void singleChoiceNeedsTwoToTenOptionsAndExactlyOneCorrect() {
        assertThat(QuestionRules.check(draft(QuestionType.SINGLE_CHOICE, " Q ", List.of(o(" A ", true), o("B", false)), null)).ok()).isTrue();
        Draft clean = QuestionRules.require(draft(QuestionType.SINGLE_CHOICE, " Q ", List.of(o(" A ", true), o("B", false)), null));
        assertThat(clean.content()).isEqualTo("Q");
        assertThat(clean.options().get(0).text()).isEqualTo("A");
        assertThat(clean.marks()).isEqualByComparingTo("5");
        assertThat(clean.negativeMarks()).isEqualByComparingTo("0");

        assertThat(QuestionRules.check(draft(QuestionType.SINGLE_CHOICE, "Q", List.of(o("A", true)), null)).errors()).containsKey("options");
        assertThat(QuestionRules.check(draft(QuestionType.SINGLE_CHOICE, "Q", List.of(o("A", false), o("B", false)), null)).errors()).containsKey("options");
        assertThat(QuestionRules.check(draft(QuestionType.SINGLE_CHOICE, "Q", List.of(o("A", true), o("B", true)), null)).errors()).containsKey("options");
        List<Option> eleven = java.util.stream.IntStream.range(0, 11).mapToObj(i -> o("o" + i, i == 0)).toList();
        assertThat(QuestionRules.check(draft(QuestionType.SINGLE_CHOICE, "Q", eleven, null)).errors()).containsKey("options");
        // blank and repeated option text are reported on the option
        var errors = QuestionRules.check(draft(QuestionType.SINGLE_CHOICE, "Q", List.of(o("A", true), o(" ", false), o("a", false)), null)).errors();
        assertThat(errors).containsKeys("options[1].text", "options[2].text");
        // short-answer fields are refused on a choice question
        assertThat(QuestionRules.check(draft(QuestionType.SINGLE_CHOICE, "Q", List.of(o("A", true), o("B", false)), List.of(new Answer("x", false)))).errors())
                .containsKey("acceptedAnswers");
    }

    @Test
    void multipleChoiceNeedsAtLeastOneCorrect() {
        assertThat(QuestionRules.check(draft(QuestionType.MULTIPLE_CHOICE, "Q", List.of(o("A", true), o("B", true), o("C", false)), null)).ok()).isTrue();
        assertThat(QuestionRules.check(draft(QuestionType.MULTIPLE_CHOICE, "Q", List.of(o("A", true), o("B", true)), null)).ok()).isTrue(); // all correct is allowed
        assertThat(QuestionRules.check(draft(QuestionType.MULTIPLE_CHOICE, "Q", List.of(o("A", false), o("B", false)), null)).errors()).containsKey("options");
    }

    @Test
    void trueFalseIsNormalisedToTrueThenFalseWithOneCorrect() {
        Draft d = QuestionRules.require(draft(QuestionType.TRUE_FALSE, "Q", List.of(o(" false ", true), o("TRUE", false)), null));
        assertThat(d.options()).containsExactly(o("True", false), o("False", true));
        assertThat(QuestionRules.check(draft(QuestionType.TRUE_FALSE, "Q", List.of(o("True", true), o("Maybe", false)), null)).errors()).containsKey("options");
        assertThat(QuestionRules.check(draft(QuestionType.TRUE_FALSE, "Q", List.of(o("True", true), o("False", true)), null)).errors()).containsKey("options");
        assertThat(QuestionRules.check(draft(QuestionType.TRUE_FALSE, "Q", List.of(o("True", false), o("False", false)), null)).errors()).containsKey("options");
        assertThat(QuestionRules.check(draft(QuestionType.TRUE_FALSE, "Q", List.of(o("True", true)), null)).errors()).containsKey("options");
        assertThat(QuestionRules.check(draft(QuestionType.TRUE_FALSE, "Q", List.of(o("True", true), o("true", false)), null)).errors()).containsKey("options");
    }

    @Test
    void shortAnswerNeedsAcceptedAnswersAndNoOptions() {
        Draft d = QuestionRules.require(draft(QuestionType.SHORT_ANSWER, "Q", null, List.of(new Answer(" Paris ", false), new Answer("PARIS", true))));
        assertThat(d.acceptedAnswers()).containsExactly(new Answer("Paris", false), new Answer("PARIS", true));
        assertThat(d.options()).isEmpty();
        assertThat(QuestionRules.check(draft(QuestionType.SHORT_ANSWER, "Q", null, List.of())).errors()).containsKey("acceptedAnswers");
        assertThat(QuestionRules.check(draft(QuestionType.SHORT_ANSWER, "Q", null, List.of(new Answer("  ", false)))).errors()).containsKey("acceptedAnswers[0].answer");
        assertThat(QuestionRules.check(draft(QuestionType.SHORT_ANSWER, "Q", List.of(o("A", true)), List.of(new Answer("x", false)))).errors()).containsKey("options");
        List<Answer> eleven = java.util.stream.IntStream.range(0, 11).mapToObj(i -> new Answer("a" + i, false)).toList();
        assertThat(QuestionRules.check(draft(QuestionType.SHORT_ANSWER, "Q", null, eleven)).errors()).containsKey("acceptedAnswers");
    }

    @Test
    void descriptiveHasNeitherOptionsNorAnswers() {
        assertThat(QuestionRules.check(draft(QuestionType.DESCRIPTIVE, "Explain", null, null)).ok()).isTrue();
        assertThat(QuestionRules.check(draft(QuestionType.DESCRIPTIVE, "Explain", List.of(o("A", true)), null)).errors()).containsKey("options");
        assertThat(QuestionRules.check(draft(QuestionType.DESCRIPTIVE, "Explain", null, List.of(new Answer("x", false)))).errors()).containsKey("acceptedAnswers");
    }

    @Test
    void commonFieldsAreChecked() {
        assertThat(QuestionRules.check(draft(null, "Q", null, null)).errors()).containsKey("type");
        assertThat(QuestionRules.check(draft(QuestionType.DESCRIPTIVE, "  ", null, null)).errors()).containsKey("content");
        assertThat(QuestionRules.check(draft(QuestionType.DESCRIPTIVE, "x".repeat(5001), null, null)).errors()).containsKey("content");
        for (String bad : List.of("0", "-1", "1000.01", "1.234")) {
            Draft d = new Draft(QuestionType.DESCRIPTIVE, "Q", new BigDecimal(bad), null, null, null, null, null, null);
            assertThat(QuestionRules.check(d).errors()).as("marks " + bad).containsKey("marks");
        }
        Draft ok = new Draft(QuestionType.DESCRIPTIVE, "Q", new BigDecimal("1000"), new BigDecimal("0.25"), "  why  ", null, null, null, null);
        assertThat(QuestionRules.require(ok).explanation()).isEqualTo("why");
        assertThat(QuestionRules.check(new Draft(QuestionType.DESCRIPTIVE, "Q", null, new BigDecimal("-1"), null, null, null, null, null)).errors()).containsKey("negativeMarks");
        // every problem is reported at once, and require() throws them as a 400
        assertThatThrownBy(() -> QuestionRules.require(draft(QuestionType.SINGLE_CHOICE, " ", List.of(o("A", false)), null)))
                .isInstanceOfSatisfying(FieldValidationException.class, e -> assertThat(e.getFields()).containsKeys("content", "options"));
    }
}
