package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** One uploaded CSV of questions: previewed, then imported, cancelled or expired. Always belongs to one organisation. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "question_import")
public class QuestionImport {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organisation_id", nullable = false)
    private Long organisationId;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "file_name")
    private String fileName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ImportStatus status = ImportStatus.PREVIEWED;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "valid_rows", nullable = false)
    private int validRows;

    @Column(name = "error_rows", nullable = false)
    private int errorRows;

    @Column(name = "created_count", nullable = false)
    private int createdCount;

    @Column(name = "skipped_count", nullable = false)
    private int skippedCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "committed_at")
    private Instant committedAt;

    @Column(name = "committed_by")
    private Long committedBy;

    public void moveTo(ImportStatus next) {
        status.requireMoveTo(next);
        status = next;
    }

    public void requireNotPastExpiry(Instant now) {
        if (status == ImportStatus.PREVIEWED && !expiresAt.isAfter(now)) {
            throw new ConflictException("This import has expired; upload the file again");
        }
    }
}
