package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.project.quizmasterbackend.models.Category;

/** The quiz JSON of the old /api/quiz endpoints (and nested in questions and results): unchanged shape. */
public record LegacyQuizView(Long quizId, String title, String description, @JsonProperty("isActive") boolean isActive,
                             int numOfQuestions, Category category) {
}
