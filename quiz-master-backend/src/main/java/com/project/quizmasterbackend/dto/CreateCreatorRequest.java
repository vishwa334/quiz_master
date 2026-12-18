package com.project.quizmasterbackend.dto;

/** POST /api/me/creator. Both fields are validated by the service (400 with "fields"). */
public record CreateCreatorRequest(String displayName, String slug) {
}
