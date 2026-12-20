package com.project.quizmasterbackend.pdf;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfWriter;
import com.project.quizmasterbackend.models.OrganisationType;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;

import static com.project.quizmasterbackend.pdf.PdfSupport.*;

/** The certificate as an A4 landscape PDF with the issuer's logo (or the Quiz Master mark), the student's name, the quiz, the outcome, the date and a QR code to the verification page. */
public final class CertificatePdf {

    /** Everything printed on a certificate. grade is null when the quiz does not show grades. */
    public record Data(String studentName, String quizTitle, String issuerName, OrganisationType issuerType, BigDecimal percentage,
                       String grade, Instant issuedAt, String verificationCode, String verifyUrl, boolean revoked) {
    }

    private CertificatePdf() {
    }

    public static byte[] render(Data d, PdfImages images) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(32 * 1024);
        Document doc = new Document(PageSize.A4.rotate(), 36, 36, 36, 36);
        PdfFonts.Scope fonts = null;
        try {
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            fonts = PdfFonts.open(writer);
            doc.addTitle("Certificate - " + safe(d.studentName()));
            doc.addAuthor("Quiz Master");
            doc.addCreator("Quiz Master");
            doc.addSubject("Certificate, verification code " + d.verificationCode());
            doc.addKeywords(d.verificationCode());
            doc.open();
            draw(writer.getDirectContent(), d, images);
        } catch (DocumentException e) {
            throw new IllegalStateException("Could not build the certificate PDF", e);
        } finally {
            if (doc.isOpen()) doc.close();
            if (fonts != null) fonts.close();
        }
        return out.toByteArray();
    }

    private static void draw(PdfContentByte cb, CertificatePdf.Data d, PdfImages images) throws DocumentException {
        float w = PageSize.A4.getHeight(), h = PageSize.A4.getWidth(); // landscape
        cb.saveState();
        cb.setColorStroke(INDIGO);
        cb.setLineWidth(3);
        cb.rectangle(24, 24, w - 48, h - 48);
        cb.stroke();
        cb.setLineWidth(0.8f);
        cb.rectangle(32, 32, w - 64, h - 64);
        cb.stroke();
        cb.restoreState();

        Image logo = d.issuerType() == OrganisationType.COLLEGE ? image(images.logo()) : null;
        float logoSize = 70;
        if (logo != null) drawFitted(cb, logo, w / 2 - logoSize / 2, h - 60 - logoSize, logoSize, logoSize);
        else drawQuizMasterMark(cb, w / 2 - logoSize / 2, h - 60 - logoSize, logoSize);

        float cx = w / 2, base = h - 60 - logoSize;
        text(cb, Element.ALIGN_CENTER, safe(d.issuerName()).toUpperCase(Locale.ROOT), 11, false, MUTED, cx, base - 20, 0);
        text(cb, Element.ALIGN_CENTER, "Certificate of Achievement", 34, true, INDIGO, cx, base - 70, 0);
        text(cb, Element.ALIGN_CENTER, "This is to certify that", 13, false, MUTED, cx, base - 105, 0);
        text(cb, Element.ALIGN_CENTER, d.studentName(), fit(d.studentName(), 30, w - 160), true, INK, cx, base - 150, 0);
        text(cb, Element.ALIGN_CENTER, "has passed the quiz", 13, false, MUTED, cx, base - 180, 0);
        text(cb, Element.ALIGN_CENTER, d.quizTitle(), fit(d.quizTitle(), 20, w - 160), true, INK, cx, base - 208, 0);
        String score = (d.percentage() == null ? "" : "with " + d.percentage().stripTrailingZeros().toPlainString() + "%")
                + (d.grade() == null ? "" : (d.percentage() == null ? "" : ", ") + "grade " + safe(d.grade()));
        if (!score.isEmpty()) text(cb, Element.ALIGN_CENTER, score, 13, false, MUTED, cx, base - 232, 0);

        // bottom row: date on the left, QR and code on the right
        text(cb, Element.ALIGN_LEFT, "Date of issue", 10, false, MUTED, 60, 92, 0);
        text(cb, Element.ALIGN_LEFT, date(d.issuedAt()), 14, true, INK, 60, 72, 0);
        text(cb, Element.ALIGN_RIGHT, "Verification code", 10, false, MUTED, w - 60 - 90, 100, 0);
        text(cb, Element.ALIGN_RIGHT, d.verificationCode(), 15, true, INK, w - 60 - 90, 80, 0);
        text(cb, Element.ALIGN_RIGHT, d.verifyUrl(), 8, false, MUTED, w - 60 - 90, 64, 0);
        text(cb, Element.ALIGN_CENTER, "Powered by Quiz Master", 8, false, MUTED, w / 2, 44, 0);
        drawQr(cb, d.verifyUrl(), w - 60 - 78, 48, 78);

        if (d.revoked()) text(cb, Element.ALIGN_CENTER, "REVOKED", 60, true, BAD, w / 2, h / 2 - 20, 20);
    }

    /** A font size that keeps the text inside the width (never larger than the wanted size). */
    private static float fit(String text, float wanted, float width) {
        float textWidth = width(text, wanted, true);
        return textWidth <= width ? wanted : Math.max(10, wanted * width / textWidth);
    }
}
