package com.project.quizmasterbackend.pdf;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;

import static com.project.quizmasterbackend.pdf.PdfSupport.*;

/**
 * The payment receipt as an A4 portrait PDF: receipt number, date, buyer, what was bought and from whom, the amount, any refunds so far,
 * and a clear banner when the payment was a DEMO one (no money moved). Pure: the caller hands over the data.
 */
public final class ReceiptPdf {

    /** amounts are whole paise; demo = the payment moved no money. */
    public record Receipt(String ref, Instant paidAt, String buyerName, String buyerEmail, String itemTitle, String soldBy, long amountPaise,
                          String currency, long refundedPaise, String status, boolean demo) {
    }

    private ReceiptPdf() {
    }

    public static String money(long paise, String currency) {
        return (currency == null ? "INR" : currency) + " " + BigDecimal.valueOf(paise, 2).toPlainString();
    }

    public static byte[] render(Receipt r) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(16 * 1024);
        Document doc = new Document(PageSize.A4, 40, 40, 138, 80);
        try {
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            doc.addTitle("Receipt " + safe(r.ref()));
            doc.addAuthor("Quiz Master");
            doc.addCreator("Quiz Master");
            doc.addSubject(r.demo() ? "Demo payment receipt (no money moved)" : "Payment receipt");
            doc.open();
            header(writer.getDirectContent(), r);
            body(doc, r);
            PdfContentByte cb = writer.getDirectContent();
            cb.beginText();
            cb.setFontAndSize(font(8, false, MUTED).getBaseFont(), 8);
            cb.setColorFill(MUTED);
            cb.showTextAligned(Element.ALIGN_CENTER, "Powered by Quiz Master", PageSize.A4.getWidth() / 2, 28, 0);
            cb.endText();
        } catch (DocumentException e) {
            throw new IllegalStateException("Could not build the receipt PDF", e);
        } finally {
            if (doc.isOpen()) doc.close();
        }
        return out.toByteArray();
    }

    private static void header(PdfContentByte cb, Receipt r) {
        float top = PageSize.A4.getHeight() - 40;
        drawQuizMasterMark(cb, 40, top - 64, 64);
        cb.beginText();
        cb.setFontAndSize(font(10, false, MUTED).getBaseFont(), 10);
        cb.setColorFill(MUTED);
        cb.showTextAligned(Element.ALIGN_LEFT, "QUIZ MASTER", 118, top - 18, 0);
        cb.setFontAndSize(font(22, true, INDIGO).getBaseFont(), 24);
        cb.setColorFill(INDIGO);
        cb.showTextAligned(Element.ALIGN_LEFT, "Payment Receipt", 118, top - 46, 0);
        if (r.demo()) {
            cb.setFontAndSize(font(9, true, BAD).getBaseFont(), 9);
            cb.setColorFill(BAD);
            cb.showTextAligned(Element.ALIGN_LEFT, "DEMO PAYMENT - NO MONEY WAS CHARGED", 118, top - 62, 0);
        }
        cb.endText();
        cb.saveState();
        cb.setColorStroke(INDIGO);
        cb.setLineWidth(1.5f);
        cb.moveTo(40, top - 74);
        cb.lineTo(PageSize.A4.getWidth() - 40, top - 74);
        cb.stroke();
        cb.restoreState();
    }

    private static void body(Document doc, Receipt r) throws DocumentException {
        PdfPTable t = new PdfPTable(new float[]{1, 2});
        t.setWidthPercentage(100);
        t.setSpacingBefore(8);
        kv(t, "Receipt no.", r.ref());
        kv(t, "Date", date(r.paidAt()));
        kv(t, "Status", r.status().replace('_', ' '));
        kv(t, "Billed to", r.buyerName());
        kv(t, "Email", r.buyerEmail());
        kv(t, "Item", r.itemTitle());
        kv(t, "Sold by", r.soldBy());
        doc.add(t);

        PdfPTable amounts = new PdfPTable(new float[]{3, 1});
        amounts.setWidthPercentage(100);
        amounts.setSpacingBefore(14);
        amounts.addCell(cell("Amount paid", font(11, true, INK), Element.ALIGN_LEFT, PANEL));
        amounts.addCell(cell(money(r.amountPaise(), r.currency()), font(11, true, INK), Element.ALIGN_RIGHT, PANEL));
        if (r.refundedPaise() > 0) {
            amounts.addCell(cell("Refunded so far", font(10, false, BAD), Element.ALIGN_LEFT, null));
            amounts.addCell(cell("- " + money(r.refundedPaise(), r.currency()), font(10, false, BAD), Element.ALIGN_RIGHT, null));
            amounts.addCell(cell("Net paid", font(10, true, INK), Element.ALIGN_LEFT, null));
            amounts.addCell(cell(money(r.amountPaise() - r.refundedPaise(), r.currency()), font(10, true, INK), Element.ALIGN_RIGHT, null));
        }
        doc.add(amounts);

        Paragraph note = new Paragraph(r.demo()
                ? "This receipt is for a demo purchase made while Quiz Master runs in demo payment mode. It is not a tax invoice and no money moved."
                : "Keep this receipt for your records. Quote the receipt number if you need help with this payment.", font(9, false, MUTED));
        note.setSpacingBefore(16);
        doc.add(note);
    }

    private static void kv(PdfPTable t, String label, String value) {
        t.addCell(cell(label, font(9.5f, true, MUTED), Element.ALIGN_LEFT, null));
        t.addCell(cell(value == null || value.isBlank() ? "-" : value, font(10, false, INK), Element.ALIGN_LEFT, null));
    }
}
