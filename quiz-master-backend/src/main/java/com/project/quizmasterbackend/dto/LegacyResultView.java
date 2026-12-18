package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.QuizResult;

/** The result JSON of the old /api/quizResult endpoints: unchanged shape (quizResId, userId, totalObtainedMarks, attemptDatetime, quiz). */
public record LegacyResultView(Long quizResId, Long userId, float totalObtainedMarks, String attemptDatetime, LegacyQuizView quiz) {

    public static LegacyResultView of(QuizResult r, LegacyQuizView quiz) {
        return new LegacyResultView(r.getQuizResId(), r.getUserId(), r.getTotalObtainedMarks(), r.getAttemptDatetime(), quiz);
    }
}
