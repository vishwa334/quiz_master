package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.support.LegacyScoring;
import com.project.quizmasterbackend.support.LegacyScoring.Scorable;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The marks of the old exam page: the question's marks (5 by default, the same as the old fixed 5 per question). */
class QuizResultControllerTest {

    private static Scorable q(long id, String correct) {
        return new Scorable(id, BigDecimal.valueOf(5), correct);
    }

    @Test
    void countsOnlyThisQuizsQuestions() {
        List<Scorable> quiz = List.of(q(1, "option1"), q(2, "option3"));
        Map<String, String> answers = new HashMap<>();
        answers.put("1", "option1");   // correct
        answers.put("2", "option2");   // wrong
        answers.put("99", "option1");  // question of another quiz: ignored
        assertThat(LegacyScoring.score(quiz, answers)).isEqualByComparingTo("5");
    }

    @Test
    void nullAnswersScoreZero() {
        assertThat(LegacyScoring.score(List.of(q(1, "option1")), null)).isEqualByComparingTo("0");
    }

    @Test
    void marksOfEachQuestionAreAdded() {
        List<Scorable> quiz = List.of(new Scorable(1, new BigDecimal("2.5"), "option1"), new Scorable(2, BigDecimal.TEN, "option2"));
        assertThat(LegacyScoring.score(quiz, Map.of("1", "option1", "2", "option2"))).isEqualByComparingTo("12.5");
    }
}
