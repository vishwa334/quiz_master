package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.models.QuizResult;

import java.util.List;

public interface QuizResultService {
    QuizResult addQuizResult(QuizResult quizResult);
    List<QuizResult> getQuizResults();
    List<QuizResult> getQuizResultsByUser(Long userId);
    CursorPage<QuizResult> getQuizResultsPage(Long cursor, int limit);
}
