package com.project.quizmasterbackend.dto;

/**
 * An edit or a preview of a template. version (optional, saves only) is the version the editor loaded: a different one is a 409
 * STALE_TEMPLATE. Field problems come back as 400 VALIDATION_FAILED with a message per field (subject, html, text).
 */
public record EmailTemplateRequest(String subject, String html, String text, Integer version) {
}
