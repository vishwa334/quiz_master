package com.project.quizmasterbackend.dto;

import java.util.List;

/** attachments: the PDFs this email carries (kind and file name; the bytes are built when it is sent). */
public record EmailDetailView(EmailView email, List<EmailAttemptView> attempts, List<Attachment> attachments) {

    public record Attachment(String kind, String filename, long refId) {
    }

    public EmailDetailView(EmailView email, List<EmailAttemptView> attempts) {
        this(email, attempts, List.of());
    }
}
