package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.email.AttachmentRenderer;
import com.project.quizmasterbackend.email.EmailAttachmentRef;
import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.payments.ReceiptService;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Builds the PDF of an email attachment at send time with the Phase 9 builders (result card, certificate). Nothing is stored: a retry
 * builds it again, a revoked certificate or an unpublished attempt gives no attachment (the email still carries its link).
 */
@Component
public class PdfAttachmentRenderer implements AttachmentRenderer {

    private final ResultCardService cards;
    private final CertificateService certificates;
    private final ReceiptService receipts;

    public PdfAttachmentRenderer(ResultCardService cards, CertificateService certificates, ReceiptService receipts) {
        this.cards = cards;
        this.certificates = certificates;
        this.receipts = receipts;
    }

    @Override
    public Optional<OutgoingEmail.Attachment> render(EmailAttachmentRef ref) {
        Optional<ResultCardService.Pdf> pdf = switch (ref.kind()) {
            case RESULT_CARD -> cards.pdfForEmail(ref.refId());
            case CERTIFICATE -> certificates.pdfForEmail(ref.refId());
            case PAYMENT_RECEIPT -> receipts.pdfForEmail(ref.refId());
        };
        // The file name comes from the reference stored when the email was queued (it never changes after that).
        return pdf.map(p -> new OutgoingEmail.Attachment(ref.filename(), "application/pdf", p.bytes()));
    }
}
