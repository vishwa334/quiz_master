package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** temporaryPassword is shown once, and only when a new user was created. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CreateMemberResponse(MemberView member, String temporaryPassword) {
}
