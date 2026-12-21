package com.project.quizmasterbackend.email;

/** What an email attachment is built from at send time (the PDF bytes are never stored). */
public enum EmailAttachmentKind {
    /** ref_id is a quiz_attempt id: the result card PDF. */
    RESULT_CARD,
    /** ref_id is a certificate id: the certificate PDF. */
    CERTIFICATE,
    /** ref_id is a payment id: the payment receipt PDF (Phase 11). */
    PAYMENT_RECEIPT
}
