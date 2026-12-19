package com.project.quizmasterbackend.email;

import java.util.List;

/** A fully rendered email as handed to a provider. */
public record OutgoingEmail(long outboxId, String fromAddress, String fromName, String toAddress, String toName,
                            String subject, String bodyText, String bodyHtml, List<Attachment> attachments) {

    /** A built PDF (or other file) to deliver with the email. Lives only while the email is being sent. */
    public record Attachment(String filename, String contentType, byte[] content) {
        /** Never prints the bytes. */
        @Override
        public String toString() {
            return "Attachment[" + filename + ", " + (content == null ? 0 : content.length) + " bytes]";
        }
    }

    public OutgoingEmail {
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
    }

    public OutgoingEmail(long outboxId, String fromAddress, String fromName, String toAddress, String toName,
                         String subject, String bodyText, String bodyHtml) {
        this(outboxId, fromAddress, fromName, toAddress, toName, subject, bodyText, bodyHtml, List.of());
    }

    /** Never prints the bodies (they may hold personal data). */
    @Override
    public String toString() {
        return "OutgoingEmail[outboxId=" + outboxId + "]";
    }
}
