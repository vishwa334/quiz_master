package com.project.quizmasterbackend.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Platform admin creates a college directly (ACTIVE) together with its first college admin. */
public record CreateOrganisationRequest(
        @NotBlank @Size(max = 200) String name,
        @Email @Size(max = 255) String contactEmail,
        @Size(max = 20) String contactPhone,
        @Size(max = 500) String address,
        @NotNull @Valid CollegeAdmin collegeAdmin) {

    public record CollegeAdmin(
            @NotBlank @Size(max = 100) String firstName,
            @Size(max = 100) String lastName,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 3, max = 100)
            @Pattern(regexp = "[A-Za-z0-9._@-]+", message = "may contain letters, digits and . _ @ - only") String username) {
    }
}
