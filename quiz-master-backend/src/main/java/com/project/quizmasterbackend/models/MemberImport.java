package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** One uploaded CSV of members: previewed, then imported, cancelled or expired. Always belongs to one organisation. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "member_import")
public class MemberImport {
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

    @Column(name = "existing_user_rows", nullable = false)
    private int existingUserRows;

    @Column(name = "error_rows", nullable = false)
    private int errorRows;

    @Column(name = "created_count", nullable = false)
    private int createdCount;

    @Column(name = "added_count", nullable = false)
    private int addedCount;

    @Column(name = "skipped_count", nullable = false)
    private int skippedCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "credentials_state", nullable = false)
    private CredentialsState credentialsState = CredentialsState.NONE;

    @Column(name = "credentials_expires_at")
    private Instant credentialsExpiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "committed_at")
    private Instant committedAt;

    @Column(name = "committed_by")
    private Long committedBy;

    /** Moves to another state; illegal moves throw ConflictException (409). */
    public void moveTo(ImportStatus next) {
        status.requireMoveTo(next);
        status = next;
    }

    /** True when the 24 h window has passed (the scheduler marks it EXPIRED later, but it can no longer be committed). */
    public boolean isPastExpiry(Instant now) {
        return status == ImportStatus.PREVIEWED && !expiresAt.isAfter(now);
    }

    public void requireNotPastExpiry(Instant now) {
        if (isPastExpiry(now)) throw new ConflictException("This import has expired; upload the file again");
    }
}
