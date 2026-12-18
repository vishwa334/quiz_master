package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.project.quizmasterbackend.models.Category;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The quiz JSON of the old /api/quiz endpoints (and nested in questions and results). The first six fields are the
 * original shape; the rest were added so the old pages show real figures: total marks (ACTIVE questions, with per-quiz
 * overrides), duration, instructions, attempt limit, pass marks, window and the caller's attempts used. Null ones are omitted.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LegacyQuizView(Long quizId, String title, String description, @JsonProperty("isActive") boolean isActive,
                             int numOfQuestions, Category category,
                             BigDecimal maxMarks, Integer durationMinutes, String instructions, Integer maxAttempts,
                             BigDecimal passMarks, Instant startsAt, Instant endsAt, Long attemptsUsed) {
}
