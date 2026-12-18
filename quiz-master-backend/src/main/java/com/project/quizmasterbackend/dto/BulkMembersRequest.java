package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.BulkMemberAction;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** One action for up to 200 memberships of the caller's college. */
public record BulkMembersRequest(
        @NotNull BulkMemberAction action,
        @NotEmpty @Size(max = 200, message = "at most 200 memberships at a time") List<Long> membershipIds,
        @Size(max = 500) String reason) {
}
