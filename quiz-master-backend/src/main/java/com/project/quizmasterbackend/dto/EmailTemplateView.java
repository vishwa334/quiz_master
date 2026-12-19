package com.project.quizmasterbackend.dto;

import java.time.Instant;
import java.util.List;

/**
 * One template for the editor: what is in use now (subject, html, text), the built-in text (defaultSubject, defaultHtml, defaultText)
 * and the placeholders that may be used. html is the content block (the shared Quiz Master layout is added around it).
 */
public record EmailTemplateView(String key, String label, String description, boolean critical, boolean customised, Integer version,
                                String subject, String html, String text, String defaultSubject, String defaultHtml, String defaultText,
                                List<Placeholder> placeholders, Instant updatedAt, Long updatedBy) {

    public record Placeholder(String name, String description, String sample) {
    }
}
