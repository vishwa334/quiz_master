package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.quizmasterbackend.models.CertificateStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A certificate. revokeReason and the student fields are only filled for staff; a student sees their own list without them.
 * grade is null when the quiz does not show grades.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CertificateView(Long id, Long attemptId, Long quizId, String quizTitle, String ownerName, String studentName,
                              CertificateStatus status, String verificationCode, String verifyUrl, BigDecimal percentage, String grade,
                              Instant issuedAt, Instant revokedAt, String revokeReason) {
}
