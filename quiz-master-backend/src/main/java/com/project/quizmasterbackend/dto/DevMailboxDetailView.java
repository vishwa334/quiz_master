package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.email.DevMailboxMessage;

import java.time.Instant;

/** The stored email with both bodies; the frontend must show the HTML in a sandboxed iframe. */
public record DevMailboxDetailView(Long id, Long outboxId, String toAddress, String toName, String fromAddress,
                                   String subject, String bodyText, String bodyHtml, Instant createdAt, java.util.List<AttachmentInfo> attachments) {

    /** A file delivered with the email (name, type and size; the bytes are not part of this view). */
    public record AttachmentInfo(String filename, String contentType, int sizeBytes) {
    }

    public static DevMailboxDetailView from(DevMailboxMessage m) {
        return from(m, java.util.List.of());
    }

    public static DevMailboxDetailView from(DevMailboxMessage m, java.util.List<AttachmentInfo> attachments) {
        return new DevMailboxDetailView(m.getId(), m.getOutboxId(), m.getToAddress(), m.getToName(), m.getFromAddress(),
                m.getSubject(), m.getBodyText(), m.getBodyHtml(), m.getCreatedAt(), attachments);
    }
}
