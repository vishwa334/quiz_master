package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The token from the email link and the new password (same rule as changing a password: 8 to 72 characters). */
public record ResetPasswordRequest(
        @NotBlank @Size(max = 200) String token,
        @NotBlank @Size(min = 8, max = 72, message = "must be 8 to 72 characters") @MaxUtf8Bytes String newPassword) {

    /** Never prints the password or the token. */
    @Override
    public String toString() {
        return "ResetPasswordRequest[]";
    }
}
