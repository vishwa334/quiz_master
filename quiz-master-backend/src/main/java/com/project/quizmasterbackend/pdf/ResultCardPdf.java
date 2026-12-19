package com.project.quizmasterbackend.pdf;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.project.quizmasterbackend.dto.ResultCardView;
import com.project.quizmasterbackend.models.OrganisationType;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;

import static com.project.quizmasterbackend.pdf.PdfSupport.*;

/**
 * The result card as an A4 portrait PDF: the issuer's logo (or the Quiz Master mark) and name, the student's photo (or initials),
 * student, exam and score details, marks by question type, and, when published, the verification code with a QR code that opens the
 * public verification page. Pure: the caller loads the data and the pictures.
 */
public final class ResultCardPdf {

    private ResultCardPdf() {
    }

    public static byte[] render(ResultCardView card, PdfImages images) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(32 * 1024);
        Document doc = new Document(PageSize.A4, 40, 40, 138, 165);
        try {
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            doc.addTitle("Result card - " + safe(card.exam().title()));
            doc.addAuthor("Quiz Master");
            doc.addCreator("Quiz Master");
            doc.addSubject(card.verificationCode() == null ? "Result card (preview, not published)" : "Result card, verification code " + card.verificationCode());
            if (card.verificationCode() != null) doc.addKeywords(card.verificationCode());
            doc.open();
            PdfContentByte cb = writer.getDirectContent();
            header(cb, card, images);
            body(doc, card);
            footer(cb, card);
        } catch (DocumentException e) {
            throw new IllegalStateException("Could not build the result card PDF", e);
        } finally {
            if (doc.isOpen()) doc.close();
        }
        return out.toByteArray();
    }

    private static void header(PdfContentByte cb, ResultCardView card, PdfImages images) throws DocumentException {
        float top = PageSize.A4.getHeight() - 40;
        Image logo = card.branding().type() == OrganisationType.COLLEGE ? image(images.logo()) : null;
        if (logo != null) drawFitted(cb, logo, 40, top - 64, 64, 64);
        else drawQuizMasterMark(cb, 40, top - 64, 64);

        cb.beginText();
        cb.setFontAndSize(font(10, false, MUTED).getBaseFont(), 10);
        cb.setColorFill(MUTED);
        cb.showTextAligned(Element.ALIGN_LEFT, safe(card.branding().name()).toUpperCase(), 118, top - 18, 0);
        cb.setFontAndSize(font(22, true, INDIGO).getBaseFont(), 24);
        cb.setColorFill(INDIGO);
        cb.showTextAligned(Element.ALIGN_LEFT, "Result Card", 118, top - 46, 0);
        cb.endText();
        if (ResultCardView.PREVIEW.equals(card.state())) {
            cb.beginText();
            cb.setFontAndSize(font(9, true, BAD).getBaseFont(), 9);
            cb.setColorFill(BAD);
            cb.showTextAligned(Element.ALIGN_LEFT, "PREVIEW - NOT PUBLISHED YET", 118, top - 62, 0);
            cb.endText();
        }

        float pw = 64, ph = 80, px = PageSize.A4.getWidth() - 40 - pw, py = top - ph;
        Image photo = image(images.photo());
        if (photo != null) {
            drawFitted(cb, photo, px, py, pw, ph);
            cb.saveState();
            cb.setColorStroke(LINE);
            cb.rectangle(px, py, pw, ph);
            cb.stroke();
            cb.restoreState();
        } else {
            drawInitialsBox(cb, px, py, pw, ph, card.student().name());
        }
        cb.saveState();
        cb.setColorStroke(INDIGO);
        cb.setLineWidth(1.5f);
        cb.moveTo(40, top - ph - 10);
        cb.lineTo(PageSize.A4.getWidth() - 40, top - ph - 10);
        cb.stroke();
        cb.restoreState();
    }

    private static void body(Document doc, ResultCardView card) throws DocumentException {
        ResultCardView.Student s = card.student();
        PdfPTable student = section(doc, "Student");
        kv(student, "Name", s.name());
        kv(student, "Registration no.", s.registrationNo());
        if (s.departments() != null && !s.departments().isEmpty()) kv(student, "Department", String.join(", ", s.departments()));
        if (s.organisation() != null) kv(student, "College", s.organisation());
        doc.add(student);

        ResultCardView.Exam e = card.exam();
        PdfPTable exam = section(doc, "Exam");
        kv(exam, "Quiz", e.title());
        if (e.categoryPath() != null && !e.categoryPath().isEmpty()) kv(exam, "Subject", String.join(" > ", e.categoryPath()));
        kv(exam, "Attempt", "#" + e.attemptNo());
        kv(exam, "Started", dateTime(e.startedAt()));
        kv(exam, "Submitted", dateTime(e.submittedAt()));
        kv(exam, "Time taken", duration(e.timeTakenSeconds()));
        doc.add(exam);

        ResultCardView.Score sc = card.score();
        doc.add(heading("Result"));
        PdfPTable big = new PdfPTable(new float[]{3, 2, 2, 2});
        big.setWidthPercentage(100);
        big.setSpacingAfter(6);
        big.addCell(stat("Marks", num(sc.obtained()) + " / " + num(sc.maxScore()), INK));
        big.addCell(stat("Percentage", num(sc.percentage()) + "%", INK));
        big.addCell(stat("Grade", sc.grade() == null ? "-" : sc.grade(), INDIGO));
        String verdict = sc.passed() == null ? "-" : sc.passed() ? "PASS" : "FAIL";
        big.addCell(stat("Result", verdict, sc.passed() == null ? MUTED : sc.passed() ? GOOD : BAD));
        doc.add(big);

        PdfPTable facts = new PdfPTable(new float[]{1, 2});
        facts.setWidthPercentage(100);
        if (sc.passMarks() != null) kv(facts, "Pass marks", num(sc.passMarks()));
        if (sc.correct() != null) kv(facts, "Correct / incorrect / unattempted", sc.correct() + " / " + sc.incorrect() + " / " + sc.unattempted());
        doc.add(facts);

        List<ResultCardView.TypeMarks> by = sc.byType();
        if (by != null && !by.isEmpty()) {
            PdfPTable t = new PdfPTable(new float[]{3, 1, 1, 1});
            t.setWidthPercentage(100);
            t.setSpacingBefore(6);
            for (String h : new String[]{"Question type", "Questions", "Marks", "Obtained"}) {
                t.addCell(cell(h, font(9, true, MUTED), h.equals("Question type") ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, PANEL));
            }
            for (ResultCardView.TypeMarks m : by) {
                t.addCell(cell(typeLabel(m.type().name()), font(9.5f, false, INK), Element.ALIGN_LEFT, null));
                t.addCell(cell(String.valueOf(m.questions()), font(9.5f, false, INK), Element.ALIGN_RIGHT, null));
                t.addCell(cell(num(m.maxMarks()), font(9.5f, false, INK), Element.ALIGN_RIGHT, null));
                t.addCell(cell(num(m.obtainedMarks()), font(9.5f, false, INK), Element.ALIGN_RIGHT, null));
            }
            doc.add(t);
        }

        PdfPTable who = new PdfPTable(new float[]{1, 2});
        who.setWidthPercentage(100);
        who.setSpacingBefore(10);
        kv(who, "Evaluated by", card.evaluatedBy() == null ? "Automatically (objective questions)" : card.evaluatedBy());
        kv(who, "Published", card.publishedAt() == null ? "Not published yet" : dateTime(card.publishedAt()));
        doc.add(who);
    }

    private static void footer(PdfContentByte cb, ResultCardView card) {
        float w = PageSize.A4.getWidth();
        cb.saveState();
        cb.setColorStroke(LINE);
        cb.moveTo(40, 152);
        cb.lineTo(w - 40, 152);
        cb.stroke();
        cb.restoreState();
        if (card.verificationCode() != null && card.verifyUrl() != null) {
            drawQr(cb, card.verifyUrl(), 40, 52, 92);
            cb.beginText();
            cb.setFontAndSize(font(9, false, MUTED).getBaseFont(), 9);
            cb.setColorFill(MUTED);
            cb.showTextAligned(Element.ALIGN_LEFT, "Verification code", 150, 126, 0);
            cb.setFontAndSize(font(18, true, INK).getBaseFont(), 18);
            cb.setColorFill(INK);
            cb.showTextAligned(Element.ALIGN_LEFT, card.verificationCode(), 150, 104, 0);
            cb.setFontAndSize(font(9, false, MUTED).getBaseFont(), 9);
            cb.setColorFill(MUTED);
            cb.showTextAligned(Element.ALIGN_LEFT, "Scan the code or open the address below to check that this result is genuine.", 150, 86, 0);
            cb.showTextAligned(Element.ALIGN_LEFT, safe(card.verifyUrl()), 150, 72, 0);
            cb.endText();
        }
        cb.beginText();
        cb.setFontAndSize(font(8, false, MUTED).getBaseFont(), 8);
        cb.setColorFill(MUTED);
        cb.showTextAligned(Element.ALIGN_CENTER, "Powered by Quiz Master", w / 2, 28, 0);
        cb.endText();
    }

    // ---------------------------------------------------------------- pieces

    private static Paragraph heading(String text) {
        Paragraph p = new Paragraph(text.toUpperCase(), font(9, true, INDIGO));
        p.setSpacingBefore(10);
        p.setSpacingAfter(3);
        return p;
    }

    private static PdfPTable section(Document doc, String title) throws DocumentException {
        doc.add(heading(title));
        PdfPTable t = new PdfPTable(new float[]{1, 2});
        t.setWidthPercentage(100);
        return t;
    }

    private static void kv(PdfPTable t, String label, String value) {
        if (value == null || value.isBlank()) return;
        t.addCell(cell(label, font(9.5f, false, MUTED), Element.ALIGN_LEFT, null));
        t.addCell(cell(value, font(10.5f, true, INK), Element.ALIGN_LEFT, null));
    }

    private static PdfPCell stat(String label, String value, java.awt.Color color) {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.BOX);
        c.setBorderColor(LINE);
        c.setBackgroundColor(PANEL);
        c.setPadding(8);
        Paragraph l = new Paragraph(label.toUpperCase(), font(8, true, MUTED));
        Paragraph v = new Paragraph(safe(value), font(17, true, color));
        c.addElement(l);
        c.addElement(v);
        return c;
    }

    private static String num(BigDecimal v) {
        return v == null ? "-" : v.stripTrailingZeros().toPlainString();
    }

    private static String typeLabel(String type) {
        return switch (type) {
            case "SINGLE_CHOICE" -> "Single choice";
            case "MULTIPLE_CHOICE" -> "Multiple choice";
            case "TRUE_FALSE" -> "True / false";
            case "SHORT_ANSWER" -> "Short answer";
            case "DESCRIPTIVE" -> "Written (descriptive)";
            default -> type;
        };
    }
}
