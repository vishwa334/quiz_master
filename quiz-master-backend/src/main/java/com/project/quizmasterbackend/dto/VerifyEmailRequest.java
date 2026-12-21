package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VerifyEmailRequest(@NotBlank @Size(max = 200) String token) {

    @Override
    public String toString() {
        return "VerifyEmailRequest[]";
    }
}
