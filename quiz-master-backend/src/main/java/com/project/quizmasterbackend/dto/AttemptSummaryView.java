package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.AttemptStatus;

import java.time.Instant;

/** One line of a student's "my attempts" list. result is only filled when the result is PUBLISHED (see AttemptView.resultState). */
public record AttemptSummaryView(Long id, Long quizId, String quizTitle, String quizSlug, int attemptNo, AttemptStatus status,
                                 String resultState, String resultMessage, Instant startedAt, Instant submittedAt, Instant deadlineAt,
                                 AttemptResult result) {
}
