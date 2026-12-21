package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.AttemptStatus;

import java.math.BigDecimal;
import java.time.Instant;

/** One attempt in a student's result history for staff (evaluated and published attempts). grade is null when the quiz does not show grades. */
public record StudentResultItem(Long attemptId, Long quizId, String quizTitle, int attemptNo, AttemptStatus status, Instant submittedAt,
                                BigDecimal score, BigDecimal maxScore, BigDecimal percentage, String grade, Boolean passed,
                                Instant publishedAt, String verificationCode, Long certificateId) {
}
