package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/me/email: the address the person wants, and their password to prove it is them. */
public record ChangeEmailRequest(@NotBlank @Size(max = 255) String newEmail, @NotBlank @Size(max = 200) String currentPassword) {

    @Override
    public String toString() {
        return "ChangeEmailRequest[]";
    }
}
