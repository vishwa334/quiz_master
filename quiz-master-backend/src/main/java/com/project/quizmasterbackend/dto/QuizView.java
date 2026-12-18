package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.Difficulty;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A quiz for staff (and the platform admin's read-only list). questionCount / totalMarks cover every linked question.
 * editable: the caller may change this quiz's details now (author or manager, and the quiz is not archived).
 */
public record QuizView(Long id, String title, String slug, String description, String instructions, QuizStatus status,
                       QuizVisibility visibility, Difficulty difficulty, Long categoryId, String categoryTitle,
                       Long ownerOrganisationId, String ownerName, OrganisationType ownerType, Long createdBy,
                       String createdByName, Integer durationMinutes, Instant startsAt, Instant endsAt,
                       Integer maxAttempts, BigDecimal passMarks, boolean negativeMarking, boolean shuffleQuestions,
                       boolean shuffleOptions, long pricePaise, String currency, Instant publishedAt, Instant createdAt,
                       Instant updatedAt, long version, int questionCount, BigDecimal totalMarks, boolean editable) {
}
