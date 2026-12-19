package com.project.quizmasterbackend.dto;

/** A template rendered with sample data. html is a full page (layout included): show it in a sandboxed iframe. */
public record EmailTemplatePreviewView(String subject, String html, String text) {
}
