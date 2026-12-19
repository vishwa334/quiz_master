package com.project.quizmasterbackend.dto;

import java.time.Instant;

/** One save or reset of a template (a RESET row holds the text that was removed). */
public record EmailTemplateHistoryView(Long id, int version, String action, String subject, String html, String text, Long changedBy, Instant changedAt) {
}
