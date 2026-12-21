package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.OrganisationType;

import java.time.Instant;

/** A quiz in the admin's "Featured quizzes" screen. featuredRank is null for a quiz that is not pinned (a candidate). */
public record FeaturedQuizView(Long id, String title, String publicSlug, Long categoryId, String categoryTitle, String ownerName,
                               OrganisationType ownerType, Instant publishedAt, Integer featuredRank) {
}
