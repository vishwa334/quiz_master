package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** One switch: the category (for example EXAM_REMINDER) and whether the person wants it. */
public record NotificationPreferenceRequest(@NotBlank @Size(max = 30) String category, Boolean enabled) {
}
