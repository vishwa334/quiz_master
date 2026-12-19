package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.SubmitReason;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One attempt in the staff list of a quiz. score is the marks so far (final once EVALUATED); pendingCount = written answers still to mark.
 * percentage, grade (null when the quiz does not show grades) and verificationCode are fixed when the attempt is published;
 * certificateId is its live certificate, if one was issued.
 */
public record StaffAttemptItem(Long id, int attemptNo, StudentRef student, AttemptStatus status, SubmitReason submitReason,
                               Instant startedAt, Instant submittedAt, BigDecimal score, BigDecimal maxScore, Integer pendingCount,
                               Boolean passed, int integrityCount, Instant publishedAt, BigDecimal percentage, String grade,
                               String verificationCode, Long certificateId) {

    /** Who took the attempt. registrationNo only exists for college students. */
    public record StudentRef(Long userId, String name, String username, String registrationNo) {
    }
}
