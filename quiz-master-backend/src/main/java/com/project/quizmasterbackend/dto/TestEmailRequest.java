package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TestEmailRequest(@NotBlank @Email @Size(max = 255) String to) {
}
