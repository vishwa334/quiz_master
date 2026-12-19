package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.Difficulty;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.models.ReviewMode;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A quiz for staff (and the platform admin's read-only list). questionCount / totalMarks cover every linked question.
 * editable: the caller may change this quiz's details now (author or manager, and the quiz is not archived).
 * publicSlug / publicUrl: the shareable /quiz/{slug} link (null until the quiz is PUBLIC and published, or the owner reserved one);
 * canChangePublicSlug / nextPublicSlugChangeAt (YYYY-MM-DD): the owner may change it once every 30 days.
 * holdResults: results wait for the owner to publish them (otherwise objective-only results show at once).
 * showGrades: false hides the grade letter on this quiz's results. reviewMode: what a student may review after the result is published.
 */
public record QuizView(Long id, String title, String slug, String description, String instructions, QuizStatus status,
                       QuizVisibility visibility, Difficulty difficulty, Long categoryId, String categoryTitle,
                       Long ownerOrganisationId, String ownerName, OrganisationType ownerType, Long createdBy,
                       String createdByName, Integer durationMinutes, Instant startsAt, Instant endsAt,
                       Integer maxAttempts, BigDecimal passMarks, boolean negativeMarking, boolean shuffleQuestions,
                       boolean shuffleOptions, long pricePaise, String currency, Instant publishedAt, Instant createdAt,
                       Instant updatedAt, long version, int questionCount, BigDecimal totalMarks, boolean editable,
                       String publicSlug, String publicUrl, boolean canChangePublicSlug, String nextPublicSlugChangeAt,
                       Integer featuredRank, boolean holdResults, boolean showGrades, ReviewMode reviewMode) {
}
