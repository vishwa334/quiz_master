package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.Quiz;

import java.util.List;

public interface QuizService {
    Quiz addQuiz(Quiz quiz);
    List<Quiz> getQuizzes();
    /** @throws com.project.quizmasterbackend.exceptions.NotFoundException if missing */
    Quiz getQuiz(Long quizId);
    Quiz updateQuiz(Long quizId, Quiz changes);
    void deleteQuiz(Long quizId);
    List<Quiz> getQuizByCategory(Category category);
}
