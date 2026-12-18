package com.project.quizmasterbackend.dto;

/** The new creator workspace and a token already switched into it. */
public record CreateCreatorResponse(Long organisationId, String slug, String jwtToken) {
}
