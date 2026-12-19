package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.QuestionType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnswerRulesTest {

    static ExamSnapshot.Q q(QuestionType type, int options) {
        List<ExamSnapshot.Opt> opts = new java.util.ArrayList<>();
        for (int i = 1; i <= options; i++) opts.add(new ExamSnapshot.Opt(100 + i, i, "o" + i, i == 1));
        return new ExamSnapshot.Q(1, type, "t", null, BigDecimal.ONE, BigDecimal.ZERO, null, opts, List.of());
    }

    @Test
    void singleChoiceTakesOneOptionOfTheQuestion() {
        ExamSnapshot.Q q = q(QuestionType.SINGLE_CHOICE, 3);
        assertThat(AnswerRules.clean(q, List.of(101L), null, "").selectedOptionIds()).containsExactly(101L);
        assertThat(AnswerRules.clean(q, List.of(), null, "").blank()).isTrue();
        assertThat(AnswerRules.clean(q, null, null, "").blank()).isTrue();
        assertThatThrownBy(() -> AnswerRules.clean(q, List.of(101L, 102L), null, "")).isInstanceOf(FieldValidationException.class)
                .satisfies(e -> assertThat(((FieldValidationException) e).getFields()).containsKey("selectedOptionIds"));
        assertThatThrownBy(() -> AnswerRules.clean(q, List.of(999L), null, "")).isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> AnswerRules.clean(q, List.of(101L), "text", "")).isInstanceOf(FieldValidationException.class);
    }

    @Test
    void trueFalseTakesOneOptionOnly() {
        assertThatThrownBy(() -> AnswerRules.clean(q(QuestionType.TRUE_FALSE, 2), List.of(101L, 102L), null, "")).isInstanceOf(FieldValidationException.class);
    }

    @Test
    void multipleChoiceTakesSeveralDistinctOptions() {
        ExamSnapshot.Q q = q(QuestionType.MULTIPLE_CHOICE, 4);
        assertThat(AnswerRules.clean(q, List.of(101L, 103L, 101L), null, "").selectedOptionIds()).containsExactly(101L, 103L);
    }

    @Test
    void textQuestionsTakeTextOnlyWithinTheirLimits() {
        ExamSnapshot.Q shortQ = q(QuestionType.SHORT_ANSWER, 0), essay = q(QuestionType.DESCRIPTIVE, 0);
        assertThat(AnswerRules.clean(shortQ, null, "Paris", "").text()).isEqualTo("Paris");
        assertThat(AnswerRules.clean(shortQ, List.of(), "", "").text()).isNull();
        assertThatThrownBy(() -> AnswerRules.clean(shortQ, null, "x".repeat(1001), "")).isInstanceOf(FieldValidationException.class);
        assertThat(AnswerRules.clean(essay, null, "x".repeat(10000), "").text()).hasSize(10000);
        assertThatThrownBy(() -> AnswerRules.clean(essay, null, "x".repeat(10001), "")).isInstanceOf(FieldValidationException.class);
        assertThatThrownBy(() -> AnswerRules.clean(essay, List.of(1L), null, "")).isInstanceOf(FieldValidationException.class);
    }

    @Test
    void nulCharactersAreRemovedAndFieldNamesGetThePrefix() {
        assertThat(AnswerRules.clean(q(QuestionType.DESCRIPTIVE, 0), null, "a\u0000b", "").text()).isEqualTo("ab");
        assertThatThrownBy(() -> AnswerRules.clean(q(QuestionType.SINGLE_CHOICE, 2), List.of(555L), null, "answers[3]."))
                .satisfies(e -> assertThat(((FieldValidationException) e).getFields()).containsKey("answers[3].selectedOptionIds"));
    }
}
