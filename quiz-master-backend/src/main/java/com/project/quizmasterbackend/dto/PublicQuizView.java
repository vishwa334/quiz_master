package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.Difficulty;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Everything the public landing page of a quiz shows. Never contains questions, options or answers, and never an
 * organisation id, email or author. requiresExamEngine: it has question types the current exam page cannot show.
 */
public record PublicQuizView(Long id, String slug, String title, String description, String instructions, PublicQuizOwner owner,
                             Long categoryId, String categoryTitle, Difficulty difficulty, int questionCount,
                             Integer durationMinutes, BigDecimal totalMarks, BigDecimal passMarks, boolean negativeMarking,
                             long pricePaise, String currency, boolean free, Integer maxAttempts, PublicQuizWindow window,
                             boolean requiresExamEngine, Instant publishedAt, String shareUrl) {
}
