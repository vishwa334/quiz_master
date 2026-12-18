package com.project.quizmasterbackend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Public application of a college; the applicant becomes its (pending) college admin. */
public record CollegeApplicationRequest(
        @NotBlank @Size(max = 200) String collegeName,
        @NotBlank @Email @Size(max = 255) String contactEmail,
        @Size(max = 20) String contactPhone,
        @Size(max = 500) String address,
        @NotNull @Valid Applicant applicant) {

    public record Applicant(
            @NotBlank @Size(max = 100) String firstName,
            @Size(max = 100) String lastName,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 3, max = 100)
            @Pattern(regexp = "[A-Za-z0-9._@-]+", message = "may contain letters, digits and . _ @ - only") String username,
            @NotBlank @Size(min = 8, max = 72, message = "must be 8 to 72 characters") String password) {
    }
}
