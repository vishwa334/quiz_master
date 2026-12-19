package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.ContactStatus;
import jakarta.validation.constraints.NotNull;

public record ContactStatusRequest(@NotNull ContactStatus status) {
}
