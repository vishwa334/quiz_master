package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Create (parentId = the subject for a subcategory, empty for a subject) or update (parentId is ignored: no moving). */
public record CategoryRequest(@NotBlank @Size(max = 255) String title,
                              @Size(max = 255) String description,
                              Long parentId,
                              @Size(min = 3, max = 80) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "Use lower-case letters, digits and single hyphens") String slug,
                              @Min(0) @Max(100000) Integer sortOrder) {
}
