package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/** The complete ordered list of pinned quizzes (first = shown first). An empty list unpins everything. */
public record FeaturedQuizzesRequest(@NotNull List<Long> quizIds) {
}
