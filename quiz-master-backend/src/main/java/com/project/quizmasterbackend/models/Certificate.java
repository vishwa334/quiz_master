package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A certificate staff issued for a published, passed attempt. Move along the state machine only through {@link #revoke}. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "certificate")
public class Certificate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attempt_id", nullable = false, updatable = false)
    private Long attemptId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    /** The organisation that owns the quiz (copied from the attempt). */
    @Column(name = "organisation_id", nullable = false, updatable = false)
    private Long organisationId;

    @Column(name = "verification_code", nullable = false, updatable = false)
    private String verificationCode;

    @Column(name = "issued_by")
    private Long issuedBy;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt = Instant.now();

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private CertificateStatus status = CertificateStatus.ISSUED;

    @Column(name = "revoked_by")
    private Long revokedBy;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoke_reason")
    private String revokeReason;

    /** ISSUED to REVOKED (an illegal move is a 409). */
    public void revoke(Long by, String reason, Instant now) {
        status.requireMoveTo(CertificateStatus.REVOKED);
        status = CertificateStatus.REVOKED;
        revokedBy = by;
        revokedAt = now;
        revokeReason = reason;
    }
}
