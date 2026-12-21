package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.OrganisationStatus;

import java.time.Instant;

/** A creator in the platform admin's list. id is the creator workspace id used by suspend and reactivate. */
public record CreatorAdminView(Long id, String displayName, String slug, String ownerUsername, String ownerEmail,
                               OrganisationStatus status, String statusReason, Instant createdAt) {
}
