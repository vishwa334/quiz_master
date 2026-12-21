package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.MembershipRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** An existing user asks to join a college through a department join code. */
public record JoinRequest(
        @NotBlank @Size(max = 12) String joinCode,
        @NotNull MembershipRole joinAs,
        @Size(max = 50) String registrationNo) {
}
