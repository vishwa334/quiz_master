package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.Difficulty;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.support.QuizAccessPolicy;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One exam in a student's "My exams" list. state is UPCOMING / AVAILABLE / CLOSED by the exam window. canStart is false
 * with a blockedReason (EXAM_NOT_OPEN, EXAM_CLOSED, ATTEMPTS_EXHAUSTED) when the student cannot start it now.
 * Every question type is taken in the exam engine, so engineRequired (the quiz has question types the old exam page cannot
 * show) no longer blocks anything; it is kept for information. inProgressAttemptId: the student has a running attempt whose
 * time has not run out; it can be resumed whatever the exam window says. Counts cover ACTIVE questions.
 */
public record ExamCardView(Long id, String title, String slug, String description, Long categoryId, String categoryTitle,
                           Difficulty difficulty, Integer durationMinutes, int questionCount, BigDecimal totalMarks,
                           BigDecimal passMarks, boolean negativeMarking, Instant startsAt, Instant endsAt,
                           QuizAccessPolicy.WindowState state, Integer maxAttempts, long attemptsUsed, boolean engineRequired,
                           boolean canStart, String blockedReason, Long ownerOrganisationId, String ownerName, OrganisationType ownerType,
                           String source, Long inProgressAttemptId) {
}
