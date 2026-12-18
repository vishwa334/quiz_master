package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.support.QuizAccessPolicy;

/**
 * What the signed-in person can do with a public quiz right now. blockedReason (null when canStart): WINDOW (not open yet or
 * closed, see windowState), ATTEMPTS (all attempts used), PAYMENT_REQUIRED, REQUIRES_EXAM_ENGINE.
 */
public record MyQuizStatusView(Long quizId, String slug, long attemptsUsed, Integer maxAttempts, boolean canStart,
                               String blockedReason, QuizAccessPolicy.WindowState windowState) {
}
