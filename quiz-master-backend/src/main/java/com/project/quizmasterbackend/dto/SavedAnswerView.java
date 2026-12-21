package com.project.quizmasterbackend.dto;

import java.time.Instant;

/** Answer of PUT /api/attempts/{id}/answers...: how many answers were saved, with the server clock and the deadline so the timer can re-sync. */
public record SavedAnswerView(int saved, Instant savedAt, Instant serverNow, Instant deadlineAt) {
}
