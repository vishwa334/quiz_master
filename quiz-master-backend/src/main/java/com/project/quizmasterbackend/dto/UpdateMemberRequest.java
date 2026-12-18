package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** College admin edits a member's details. Validation as for adding a member; user fields can be locked (see MemberDetailView). */
public record UpdateMemberRequest(
        @NotBlank @Size(max = 100) String firstName,
        @Size(max = 100) String lastName,
        @NotBlank @Email @Size(max = 255) String email,
        @Size(max = 20) String phone,
        @Size(max = 50) String registrationNo) {
}
