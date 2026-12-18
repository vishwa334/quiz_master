package com.project.quizmasterbackend.email;

/** A fully rendered email as handed to a provider. */
public record OutgoingEmail(long outboxId, String fromAddress, String fromName, String toAddress, String toName,
                            String subject, String bodyText, String bodyHtml) {

    /** Never prints the bodies (they may hold personal data). */
    @Override
    public String toString() {
        return "OutgoingEmail[outboxId=" + outboxId + "]";
    }
}
