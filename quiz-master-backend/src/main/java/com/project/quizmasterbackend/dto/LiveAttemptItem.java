package com.project.quizmasterbackend.dto;

import java.time.Instant;

/** A student currently taking a quiz (live monitor): progress, time left, last saved answer and how many warning events. */
public record LiveAttemptItem(Long id, int attemptNo, StaffAttemptItem.StudentRef student, Instant startedAt, Instant deadlineAt,
                              long secondsLeft, long answeredCount, int questionCount, Instant lastActivityAt, int integrityCount) {
}
