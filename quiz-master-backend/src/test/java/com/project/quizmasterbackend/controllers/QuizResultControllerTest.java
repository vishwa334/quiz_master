package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class QuizResultControllerTest {

    private static Question q(long id, String answer) {
        Question q = new Question();
        q.setQuesId(id);
        q.setAnswer(answer);
        return q;
    }

    @Test
    void countsOnlyThisQuizsQuestions() {
        Quiz quiz = new Quiz();
        quiz.getQuestions().add(q(1, "option1"));
        quiz.getQuestions().add(q(2, "option3"));
        Map<String, String> answers = new HashMap<>();
        answers.put("1", "option1");   // correct
        answers.put("2", "option2");   // wrong
        answers.put("99", "option1");  // question of another quiz: ignored
        assertThat(QuizResultController.countCorrect(quiz, answers)).isEqualTo(1);
    }

    @Test
    void nullAnswersScoreZero() {
        Quiz quiz = new Quiz();
        quiz.getQuestions().add(q(1, "option1"));
        assertThat(QuizResultController.countCorrect(quiz, null)).isZero();
    }
}
