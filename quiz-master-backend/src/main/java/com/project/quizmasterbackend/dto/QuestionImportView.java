package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.ImportStatus;
import com.project.quizmasterbackend.models.QuestionImport;

import java.time.Instant;

/** Summary of one question import. After commit: validRows = questions created, errorRows = rows skipped. */
public record QuestionImportView(Long id, ImportStatus status, String fileName, int totalRows, int validRows, int errorRows,
                                 int createdCount, int skippedCount, Long createdBy, String createdByName, Instant createdAt,
                                 Instant expiresAt, Instant committedAt) {

    public static QuestionImportView from(QuestionImport i, String createdByName) {
        return new QuestionImportView(i.getId(), i.getStatus(), i.getFileName(), i.getTotalRows(), i.getValidRows(),
                i.getErrorRows(), i.getCreatedCount(), i.getSkippedCount(), i.getCreatedBy(), createdByName, i.getCreatedAt(),
                i.getExpiresAt(), i.getCommittedAt());
    }
}
