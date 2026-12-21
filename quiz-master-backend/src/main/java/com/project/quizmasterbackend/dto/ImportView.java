package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.CredentialsState;
import com.project.quizmasterbackend.models.ImportStatus;
import com.project.quizmasterbackend.models.MemberImport;

import java.time.Instant;

/**
 * Summary of one member import. Counts are from the preview; after commit they reflect what was done (validRows =
 * accounts created, existingUserRows = people added to the college, errorRows = rows skipped).
 */
public record ImportView(Long id, ImportStatus status, String fileName, int totalRows, int validRows, int existingUserRows,
                         int errorRows, int createdCount, int addedCount, int skippedCount, boolean credentialsAvailable,
                         CredentialsState credentialsState, Instant credentialsExpiresAt, Long createdBy,
                         String createdByName, Instant createdAt, Instant expiresAt, Instant committedAt) {

    public static ImportView from(MemberImport i, String createdByName) {
        return new ImportView(i.getId(), i.getStatus(), i.getFileName(), i.getTotalRows(), i.getValidRows(),
                i.getExistingUserRows(), i.getErrorRows(), i.getCreatedCount(), i.getAddedCount(), i.getSkippedCount(),
                i.getCredentialsState() == CredentialsState.AVAILABLE, i.getCredentialsState(),
                i.getCredentialsExpiresAt(), i.getCreatedBy(), createdByName, i.getCreatedAt(), i.getExpiresAt(),
                i.getCommittedAt());
    }
}
