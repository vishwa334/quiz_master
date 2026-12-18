package com.project.quizmasterbackend.dto;

import java.util.List;

/** The pinned quizzes in order, and how many may be pinned at most. */
public record FeaturedQuizzesView(List<FeaturedQuizView> items, int max) {
}
