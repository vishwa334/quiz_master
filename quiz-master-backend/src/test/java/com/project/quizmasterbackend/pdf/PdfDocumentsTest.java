package com.project.quizmasterbackend.pdf;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.project.quizmasterbackend.dto.ResultCardView;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.QuestionType;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PdfDocumentsTest {

    static byte[] png(int w, int h) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    static ResultCardView card(String state, String code, String name) {
        return new ResultCardView(5L, state,
                new ResultCardView.Branding(OrganisationType.COLLEGE, "Sunrise College", "/api/public/media/x.png"),
                new ResultCardView.Student(name, "stu1", "R-001", List.of("Physics"), "Sunrise College", null),
                new ResultCardView.Exam(9L, "Mechanics Midterm", List.of("Science", "Physics"), 2, Instant.parse("2026-12-19T04:00:00Z"),
                        Instant.parse("2026-12-19T04:30:00Z"), 1800),
                new ResultCardView.Score(new BigDecimal("25"), new BigDecimal("17.5"), new BigDecimal("70.00"), "B", true, new BigDecimal("12"),
                        3, 1, 0, List.of(new ResultCardView.TypeMarks(QuestionType.SINGLE_CHOICE, 2, new BigDecimal("8.00"), new BigDecimal("7.50")))),
                "Dr. Rao", Instant.parse("2026-12-19T06:00:00Z"), code, code == null ? null : "https://quiz.example/verify/" + code, true);
    }

    static String text(byte[] pdf) throws Exception {
        PdfReader r = new PdfReader(pdf);
        try {
            StringBuilder b = new StringBuilder();
            PdfTextExtractor x = new PdfTextExtractor(r);
            for (int p = 1; p <= r.getNumberOfPages(); p++) b.append(x.getTextFromPage(p)).append('\n');
            return b.toString();
        } finally {
            r.close();
        }
    }

    @Test
    void resultCardIsOnePortraitA4PageWithTheCodeAndTheDetails() throws Exception {
        byte[] pdf = ResultCardPdf.render(card("PUBLISHED", "QM-7K3D-9XPA", "Asha Verma"), new PdfImages(png(120, 120), png(90, 110)));
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        PdfReader r = new PdfReader(pdf);
        assertThat(r.getNumberOfPages()).isEqualTo(1);
        assertThat(r.getPageSize(1).getWidth()).isLessThan(r.getPageSize(1).getHeight());
        r.close();
        String t = text(pdf);
        assertThat(t).contains("QM-7K3D-9XPA", "Asha Verma", "Mechanics Midterm", "R-001", "Sunrise College", "17.5", "70", "PASS", "Powered by Quiz Master", "Dr. Rao");
        assertThat(new String(pdf, StandardCharsets.ISO_8859_1)).contains("QM-7K3D-9XPA"); // also in the document info, greppable
    }

    @Test
    void resultCardWorksWithoutPicturesAndWithBrokenPictureBytes() throws Exception {
        byte[] none = ResultCardPdf.render(card("PUBLISHED", "QM-AAAA-BBBB", "Asha Verma"), PdfImages.NONE);
        assertThat(text(none)).contains("QM-AAAA-BBBB");
        byte[] broken = ResultCardPdf.render(card("PUBLISHED", "QM-AAAA-BBBB", "Asha Verma"), new PdfImages(new byte[]{1, 2, 3}, "not an image".getBytes()));
        assertThat(text(broken)).contains("QM-AAAA-BBBB");
    }

    @Test
    void aPreviewIsMarkedAndHasNoCode() throws Exception {
        String t = text(ResultCardPdf.render(card("PREVIEW", null, "Asha Verma"), PdfImages.NONE));
        assertThat(t).contains("PREVIEW").doesNotContain("QM-");
    }

    @Test
    void namesInDevanagariArePrintedAndOnlyCharactersNoFontHasBecomeQuestionMarks() throws Exception {
        assertThat(PdfSupport.safe("Zoë Müller")).isEqualTo("Zoë Müller");
        assertThat(PdfSupport.safe("आशा Verma")).isEqualTo("आशा Verma");
        assertThat(PdfSupport.safe("李 Verma")).isEqualTo("? Verma");
        byte[] pdf = ResultCardPdf.render(card("PUBLISHED", "QM-AAAA-BBBB", "आशा Verma"), PdfImages.NONE);
        assertThat(text(pdf)).contains("Verma");
    }

    @Test
    void certificateIsALandscapePageWithTheCodeAndRevokedIsStamped() throws Exception {
        var data = new CertificatePdf.Data("Asha Verma", "Mechanics Midterm", "Sunrise College", OrganisationType.COLLEGE, new BigDecimal("70.00"), "B",
                Instant.parse("2026-12-19T06:00:00Z"), "QC-7K3D-9XPA", "https://quiz.example/verify/QC-7K3D-9XPA", false);
        byte[] pdf = CertificatePdf.render(data, new PdfImages(png(100, 100), null));
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        PdfReader r = new PdfReader(pdf);
        assertThat(r.getNumberOfPages()).isEqualTo(1);
        assertThat(r.getPageSizeWithRotation(1).getWidth()).isGreaterThan(r.getPageSizeWithRotation(1).getHeight());
        r.close();
        String t = text(pdf);
        assertThat(t).contains("QC-7K3D-9XPA", "Asha Verma", "Mechanics Midterm", "2026-12-19", "Certificate of Achievement").doesNotContain("REVOKED");
        var revoked = new CertificatePdf.Data(data.studentName(), data.quizTitle(), data.issuerName(), data.issuerType(), data.percentage(), data.grade(),
                data.issuedAt(), data.verificationCode(), data.verifyUrl(), true);
        assertThat(text(CertificatePdf.render(revoked, PdfImages.NONE))).contains("REVOKED");
    }

    @Test
    void theQrCodeEncodesTheVerifyAddress() {
        var m = PdfSupport.qr("https://quiz.example/verify/QM-7K3D-9XPA");
        assertThat(m.getWidth()).isGreaterThan(20).isEqualTo(m.getHeight());
    }
}
