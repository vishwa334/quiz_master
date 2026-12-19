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
        try {
            PdfWriter writer = PdfWriter.getInstance(doc, out);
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

        cb.beginText();
        cb.setColorFill(MUTED);
        cb.setFontAndSize(font(11, false, MUTED).getBaseFont(), 11);
        cb.showTextAligned(Element.ALIGN_CENTER, safe(d.issuerName()).toUpperCase(), w / 2, h - 60 - logoSize - 20, 0);
        cb.setColorFill(INDIGO);
        cb.setFontAndSize(font(34, true, INDIGO).getBaseFont(), 34);
        cb.showTextAligned(Element.ALIGN_CENTER, "Certificate of Achievement", w / 2, h - 60 - logoSize - 70, 0);
        cb.setColorFill(MUTED);
        cb.setFontAndSize(font(13, false, MUTED).getBaseFont(), 13);
        cb.showTextAligned(Element.ALIGN_CENTER, "This is to certify that", w / 2, h - 60 - logoSize - 105, 0);
        cb.setColorFill(INK);
        cb.setFontAndSize(font(30, true, INK).getBaseFont(), fit(safe(d.studentName()), 30, w - 160));
        cb.showTextAligned(Element.ALIGN_CENTER, safe(d.studentName()), w / 2, h - 60 - logoSize - 150, 0);
        cb.setColorFill(MUTED);
        cb.setFontAndSize(font(13, false, MUTED).getBaseFont(), 13);
        cb.showTextAligned(Element.ALIGN_CENTER, "has passed the quiz", w / 2, h - 60 - logoSize - 180, 0);
        cb.setColorFill(INK);
        cb.setFontAndSize(font(20, true, INK).getBaseFont(), fit(safe(d.quizTitle()), 20, w - 160));
        cb.showTextAligned(Element.ALIGN_CENTER, safe(d.quizTitle()), w / 2, h - 60 - logoSize - 208, 0);
        String score = (d.percentage() == null ? "" : "with " + d.percentage().stripTrailingZeros().toPlainString() + "%")
                + (d.grade() == null ? "" : (d.percentage() == null ? "" : ", ") + "grade " + safe(d.grade()));
        if (!score.isEmpty()) {
            cb.setColorFill(MUTED);
            cb.setFontAndSize(font(13, false, MUTED).getBaseFont(), 13);
            cb.showTextAligned(Element.ALIGN_CENTER, score, w / 2, h - 60 - logoSize - 232, 0);
        }
        cb.endText();

        // bottom row: date on the left, QR and code on the right
        cb.beginText();
        cb.setColorFill(MUTED);
        cb.setFontAndSize(font(10, false, MUTED).getBaseFont(), 10);
        cb.showTextAligned(Element.ALIGN_LEFT, "Date of issue", 60, 92, 0);
        cb.setColorFill(INK);
        cb.setFontAndSize(font(14, true, INK).getBaseFont(), 14);
        cb.showTextAligned(Element.ALIGN_LEFT, date(d.issuedAt()), 60, 72, 0);
        cb.setColorFill(MUTED);
        cb.setFontAndSize(font(10, false, MUTED).getBaseFont(), 10);
        cb.showTextAligned(Element.ALIGN_RIGHT, "Verification code", w - 60 - 90, 100, 0);
        cb.setColorFill(INK);
        cb.setFontAndSize(font(15, true, INK).getBaseFont(), 15);
        cb.showTextAligned(Element.ALIGN_RIGHT, d.verificationCode(), w - 60 - 90, 80, 0);
        cb.setColorFill(MUTED);
        cb.setFontAndSize(font(8, false, MUTED).getBaseFont(), 8);
        cb.showTextAligned(Element.ALIGN_RIGHT, safe(d.verifyUrl()), w - 60 - 90, 64, 0);
        cb.showTextAligned(Element.ALIGN_CENTER, "Powered by Quiz Master", w / 2, 44, 0);
        cb.endText();
        drawQr(cb, d.verifyUrl(), w - 60 - 78, 48, 78);

        if (d.revoked()) {
            cb.saveState();
            cb.beginText();
            cb.setColorFill(BAD);
            cb.setFontAndSize(font(60, true, BAD).getBaseFont(), 60);
            cb.showTextAligned(Element.ALIGN_CENTER, "REVOKED", w / 2, h / 2 - 20, 20);
            cb.endText();
            cb.restoreState();
        }
    }

    /** A font size that keeps the text inside the width (never larger than the wanted size). */
    private static float fit(String text, float wanted, float width) {
        float textWidth = font(wanted, true, INK).getBaseFont().getWidthPoint(text, wanted);
        return textWidth <= width ? wanted : Math.max(10, wanted * width / textWidth);
    }
}
