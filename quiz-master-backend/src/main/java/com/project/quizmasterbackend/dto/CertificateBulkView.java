package com.project.quizmasterbackend.dto;

import java.util.List;

/** The outcome of issuing certificates for several attempts: how many were issued and which were skipped (with the reason). */
public record CertificateBulkView(int issued, int skippedCount, List<Skipped> skipped) {

    /** reason: NOT_FOUND, NOT_PUBLISHED, NOT_PASSED or ALREADY_ISSUED. */
    public record Skipped(Long attemptId, String reason) {
    }
}
