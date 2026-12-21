package com.project.quizmasterbackend.email;

import java.time.Instant;
import java.util.List;

/** A snapshot of a claimed outbox row, used to send outside the database transaction. */
public record ClaimedEmail(long id, int attemptNo, String toAddress, String toName, String subject,
                           String bodyText, String bodyHtml, Instant claimedAt, String template, List<EmailAttachmentRef> attachments) {

    public ClaimedEmail {
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
    }

    public ClaimedEmail(long id, int attemptNo, String toAddress, String toName, String subject,
                        String bodyText, String bodyHtml, Instant claimedAt) {
        this(id, attemptNo, toAddress, toName, subject, bodyText, bodyHtml, claimedAt, null, List.of());
    }

    @Override
    public String toString() {
        return "ClaimedEmail[id=" + id + ", attempt=" + attemptNo + "]";
    }
}
