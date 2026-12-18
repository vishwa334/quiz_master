package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.MembershipRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/** College admin adds a person. An existing user (found by email) only gets the membership, no new password. */
public record CreateMemberRequest(
        @NotBlank @Size(max = 100) String firstName,
        @Size(max = 100) String lastName,
        @NotBlank @Email @Size(max = 255) String email,
        @Size(min = 3, max = 100)
        @Pattern(regexp = "[A-Za-z0-9._@-]+", message = "may contain letters, digits and . _ @ - only") String username,
        @NotNull MembershipRole role,
        List<Long> departmentIds,
        @Size(max = 50) String registrationNo) {
}
