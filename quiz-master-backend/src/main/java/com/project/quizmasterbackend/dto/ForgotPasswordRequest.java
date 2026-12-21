package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The username or the email address of the account. */
public record ForgotPasswordRequest(@NotBlank @Size(max = 255) String usernameOrEmail) {
}
