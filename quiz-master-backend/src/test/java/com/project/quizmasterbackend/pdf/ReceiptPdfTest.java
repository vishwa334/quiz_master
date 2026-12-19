package com.project.quizmasterbackend.pdf;

import com.lowagie.text.pdf.PdfReader;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ReceiptPdfTest {

    static ReceiptPdf.Receipt receipt(boolean demo, long refunded, String status) {
        return new ReceiptPdf.Receipt("QP-7K3D-9XPA", Instant.parse("2026-12-19T06:00:00Z"), "Asha Verma", "asha@example.test", "Physics Midterm",
                "Quiz Master", 49_900, "INR", refunded, status, demo);
    }

    @Test
    void aReceiptIsOneA4PageWithTheReferenceDateAndAmount() throws Exception {
        byte[] pdf = ReceiptPdf.render(receipt(false, 0, "PAID"));
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        PdfReader r = new PdfReader(pdf);
        assertThat(r.getNumberOfPages()).isEqualTo(1);
        r.close();
        String t = PdfDocumentsTest.text(pdf);
        assertThat(t).contains("Payment Receipt").contains("QP-7K3D-9XPA").contains("2026-12-19").contains("Asha Verma").contains("Physics Midterm")
                .contains("INR 499.00").doesNotContain("DEMO PAYMENT");
    }

    @Test
    void aDemoReceiptSaysNoMoneyWasCharged() throws Exception {
        String t = PdfDocumentsTest.text(ReceiptPdf.render(receipt(true, 0, "PAID")));
        assertThat(t).contains("DEMO PAYMENT").contains("NO MONEY");
    }

    @Test
    void refundsAreShownWithTheNetAmount() throws Exception {
        String t = PdfDocumentsTest.text(ReceiptPdf.render(receipt(false, 10_000, "PARTIALLY_REFUNDED")));
        assertThat(t).contains("Refunded so far").contains("INR 100.00").contains("Net paid").contains("INR 399.00").contains("PARTIALLY REFUNDED");
    }

    @Test
    void textTheStandardFontCannotDrawDoesNotBreakTheDocument() throws Exception {
        ReceiptPdf.Receipt odd = new ReceiptPdf.Receipt("QP-7K3D-9XPA", Instant.now(), "\u0905\u0936\u093E", null, "\u0917\u0923\u093F\u0924", "Quiz Master", 100, "INR", 0, "PAID", false);
        assertThat(ReceiptPdf.render(odd)).isNotEmpty();
    }
}
