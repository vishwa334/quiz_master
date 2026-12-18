package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;

import java.util.List;

public interface QuestionService {
    Question addQuestion(Question question);
    List<Question> getQuestions();
    /** @throws com.project.quizmasterbackend.exceptions.NotFoundException if missing */
    Question getQuestion(Long quesId);
    Question updateQuestion(Long quesId, Question changes);
    void deleteQuestion(Long questionId);
    List<Question> getQuestionsByQuiz(Quiz quiz);
}
