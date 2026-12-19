package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The public contact form. "website" is a hidden field real visitors never fill in: a request that has it filled in is a robot, is
 * answered like a success and is not stored.
 */
public record ContactRequest(
        @NotBlank @Size(max = 200) String name,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(max = 200) String subject,
        @NotBlank @Size(max = 5000) String message,
        @Size(max = 200) String website) {
}
