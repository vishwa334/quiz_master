package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.Difficulty;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.support.QuizAccessPolicy;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One exam in a student's "My exams" list. state is UPCOMING / AVAILABLE / CLOSED by the exam window. canStart is false
 * with a blockedReason (EXAM_NOT_OPEN, EXAM_CLOSED, ATTEMPTS_EXHAUSTED, REQUIRES_EXAM_ENGINE) when the student cannot
 * start it now. engineRequired: it has question types the current exam page cannot show. Counts cover ACTIVE questions.
 */
public record ExamCardView(Long id, String title, String slug, String description, Long categoryId, String categoryTitle,
                           Difficulty difficulty, Integer durationMinutes, int questionCount, BigDecimal totalMarks,
                           BigDecimal passMarks, boolean negativeMarking, Instant startsAt, Instant endsAt,
                           QuizAccessPolicy.WindowState state, Integer maxAttempts, long attemptsUsed, boolean engineRequired,
                           boolean canStart, String blockedReason, Long ownerOrganisationId, String ownerName, OrganisationType ownerType,
                           String source) {
}
