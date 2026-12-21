package com.project.quizmasterbackend.pdf;

import com.project.quizmasterbackend.models.OrganisationType;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 14c: the PDFs print Latin and Devanagari (Hindi) names. The text is read back with PDFBox, a reader that is not the one that wrote
 * the file, and must equal what went in, with no "?" in place of a letter.
 */
class UnicodePdfTest {

    static final String HINDI = "प्रिया शर्मा";
    static final String LATIN = "Priya Sharma";
    static final String MIXED = "Priya प्रिया Sharma";

    static String extract(byte[] pdf) throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return Normalizer.normalize(new PDFTextStripper().getText(doc), Normalizer.Form.NFC).replaceAll("\\s+", " ");
        }
    }

    static String nfc(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFC);
    }

    @Test
    void resultCardPrintsHindiLatinAndMixedNames() throws Exception {
        for (String name : new String[]{HINDI, LATIN, MIXED}) {
            String text = extract(ResultCardPdf.render(PdfDocumentsTest.card("PUBLISHED", "QM-HHHH-1111", name), PdfImages.NONE));
            assertThat(text).as(name).contains(nfc(name)).contains("QM-HHHH-1111").contains("Mechanics Midterm").doesNotContain("?");
        }
    }

    @Test
    void certificatePrintsHindiLatinAndMixedNamesAndQuizTitles() throws Exception {
        for (String name : new String[]{HINDI, LATIN, MIXED}) {
            var data = new CertificatePdf.Data(name, "गणित परीक्षा Maths", "Sunrise College", OrganisationType.COLLEGE, new BigDecimal("70.00"), "B",
                    Instant.parse("2026-12-19T06:00:00Z"), "QC-HHHH-1111", "https://quiz.example/verify/QC-HHHH-1111", false);
            String text = extract(CertificatePdf.render(data, PdfImages.NONE));
            assertThat(text).as(name).contains(nfc(name)).contains(nfc("गणित परीक्षा Maths")).contains("Certificate of Achievement").doesNotContain("?");
        }
    }

    @Test
    void certificateWithAVeryLongHindiNameIsShrunkToFit() throws Exception {
        String longName = (HINDI + " ").repeat(8).trim();
        var data = new CertificatePdf.Data(longName, "Maths", "Sunrise College", OrganisationType.COLLEGE, null, null,
                Instant.parse("2026-12-19T06:00:00Z"), "QC-LONG-1111", "https://quiz.example/verify/QC-LONG-1111", true);
        String text = extract(CertificatePdf.render(data, PdfImages.NONE));
        assertThat(text).contains(nfc(longName)).contains("REVOKED");
    }

    @Test
    void receiptPrintsAHindiBuyerAndItemTitle() throws Exception {
        var r = new ReceiptPdf.Receipt("QMP-1", Instant.parse("2026-12-19T06:00:00Z"), HINDI, "priya@example.test", "हिंदी प्रश्नोत्तरी", "Sunrise College",
                49900, "INR", 0, "PAID", true);
        String text = extract(ReceiptPdf.render(r));
        assertThat(text).contains(nfc(HINDI)).contains(nfc("हिंदी प्रश्नोत्तरी")).contains("INR 499.00").doesNotContain("?");
    }

    @Test
    void aCharacterNoFontHasBecomesAQuestionMarkInsteadOfVanishing() throws Exception {
        assertThat(PdfFonts.clean("Zoë Müller")).isEqualTo("Zoë Müller");
        assertThat(PdfFonts.clean("प्रिया Verma")).isEqualTo("प्रिया Verma");
        assertThat(PdfFonts.clean("李小龍 Lee")).isEqualTo("??? Lee");
        assertThat(PdfFonts.clean("a\u0000b\n\tc  d")).isEqualTo("a b c d");
        String text = extract(ResultCardPdf.render(PdfDocumentsTest.card("PUBLISHED", "QM-AAAA-BBBB", "李小龍 Lee"), PdfImages.NONE));
        assertThat(text).contains("??? Lee");
    }

    @Test
    void theFontsAreEmbeddedAsSubsetsSoThePdfStaysSmall() throws Exception {
        byte[] pdf = ResultCardPdf.render(PdfDocumentsTest.card("PUBLISHED", "QM-HHHH-1111", MIXED), PdfImages.NONE);
        assertThat(pdf.length).isLessThan(250_000);
        Set<String> names = new HashSet<>();
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            for (var page : doc.getPages()) fonts(page.getResources(), names);
        }
        assertThat(names).anyMatch(n -> n.contains("NotoSans-")).anyMatch(n -> n.contains("NotoSansDevanagari"));
    }

    /** The fonts of a resource set and, since shaped Hindi words live in form XObjects, of the forms inside it. */
    static void fonts(org.apache.pdfbox.pdmodel.PDResources res, Set<String> names) throws Exception {
        for (var key : res.getFontNames()) {
            PDFont font = res.getFont(key);
            names.add(font.getName());
            assertThat(font.isEmbedded()).as(font.getName()).isTrue();
        }
        for (var key : res.getXObjectNames()) {
            if (res.getXObject(key) instanceof org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject form && form.getResources() != null) {
                fonts(form.getResources(), names);
            }
        }
    }
}
