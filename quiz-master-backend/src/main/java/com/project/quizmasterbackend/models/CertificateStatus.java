package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/** Certificate state machine (the single place for its rules): ISSUED to REVOKED. A revoked certificate is final; issuing again creates a new row. */
public enum CertificateStatus {
    ISSUED, REVOKED;

    public Set<CertificateStatus> allowedNext() {
        return switch (this) {
            case ISSUED -> EnumSet.of(REVOKED);
            case REVOKED -> EnumSet.noneOf(CertificateStatus.class);
        };
    }

    public boolean canMoveTo(CertificateStatus next) {
        return allowedNext().contains(next);
    }

    public void requireMoveTo(CertificateStatus next) {
        if (!canMoveTo(next)) throw new ConflictException("Certificate cannot move from " + this + " to " + next);
    }
}
