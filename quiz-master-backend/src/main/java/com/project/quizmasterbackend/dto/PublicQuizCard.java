package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.Difficulty;

import java.math.BigDecimal;
import java.time.Instant;

/** A public quiz in a list (explore, home rows, creator page). Never contains questions or answers. */
public record PublicQuizCard(Long id, String slug, String title, String summary, Long categoryId, String categoryTitle,
                             Difficulty difficulty, int questionCount, Integer durationMinutes, BigDecimal totalMarks,
                             long pricePaise, String currency, boolean free, PublicQuizOwner owner, PublicQuizWindow window,
                             Instant publishedAt) {
}
