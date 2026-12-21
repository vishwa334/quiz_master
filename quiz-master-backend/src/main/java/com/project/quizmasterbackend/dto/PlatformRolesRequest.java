package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** PUT /api/admin/users/{id}/platform-roles: the platform roles the account should have from now on, and why (required, up to 500 characters). */
public record PlatformRolesRequest(@NotNull List<String> roles, @Size(max = 500) String reason) {
}
