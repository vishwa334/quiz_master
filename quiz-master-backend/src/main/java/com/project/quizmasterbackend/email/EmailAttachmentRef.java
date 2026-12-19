package com.project.quizmasterbackend.email;

/** A PDF to attach to a queued email: what it is, which record it comes from and the file name the recipient sees. */
public record EmailAttachmentRef(EmailAttachmentKind kind, long refId, String filename) {

    public EmailAttachmentRef {
        if (kind == null) throw new IllegalArgumentException("Attachment kind is required");
        if (filename == null || filename.isBlank()) throw new IllegalArgumentException("Attachment file name is required");
    }

    public static EmailAttachmentRef resultCard(long attemptId, String filename) {
        return new EmailAttachmentRef(EmailAttachmentKind.RESULT_CARD, attemptId, filename);
    }

    public static EmailAttachmentRef certificate(long certificateId, String filename) {
        return new EmailAttachmentRef(EmailAttachmentKind.CERTIFICATE, certificateId, filename);
    }

    public static EmailAttachmentRef paymentReceipt(long paymentId, String filename) {
        return new EmailAttachmentRef(EmailAttachmentKind.PAYMENT_RECEIPT, paymentId, filename);
    }
}
