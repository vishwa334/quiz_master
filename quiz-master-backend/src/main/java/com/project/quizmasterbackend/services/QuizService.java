package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.LegacyQuizRequest;
import com.project.quizmasterbackend.dto.LegacyQuizView;
import com.project.quizmasterbackend.models.Quiz;

import java.util.List;

/** The old quiz catalogue (platform quizzes). The new management endpoints use QuizManagementService. */
public interface QuizService {
    LegacyQuizView addQuiz(LegacyQuizRequest request);
    /** Admin: every platform quiz. Others: the published platform quizzes. */
    List<LegacyQuizView> getQuizzes();
    /** @throws com.project.quizmasterbackend.exceptions.NotFoundException if missing or not visible to the caller */
    LegacyQuizView getQuiz(Long quizId);
    /** The quiz entity when the caller may see it (404 otherwise). */
    Quiz requireVisible(Long quizId);
    LegacyQuizView updateQuiz(Long quizId, LegacyQuizRequest changes);
    void deleteQuiz(Long quizId);
    List<LegacyQuizView> getQuizByCategory(Long catId);
}
