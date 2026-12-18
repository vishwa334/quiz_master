package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OrgProfileRequest(
        @NotBlank @Size(max = 200) String name,
        @Email @Size(max = 255) String contactEmail,
        @Size(max = 20) String contactPhone,
        @Size(max = 500) String address) {
}
