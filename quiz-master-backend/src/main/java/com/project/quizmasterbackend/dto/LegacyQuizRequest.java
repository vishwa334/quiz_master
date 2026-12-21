package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of the old POST/PUT /api/quiz: title, description, isActive and category.catId. */
public record LegacyQuizRequest(@NotBlank @Size(max = 255) String title,
                                @Size(max = 5000) String description,
                                @JsonProperty("isActive") boolean isActive,
                                CategoryRef category) {

    public record CategoryRef(Long catId) {
    }
}
