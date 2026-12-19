package com.project.quizmasterbackend.learning;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class PdfInspectorTest {

    @TempDir
    Path dir;

    final PdfInspector inspector = new PdfInspector();

    static byte[] pdf(int pages) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        com.lowagie.text.Document doc = new com.lowagie.text.Document();
        com.lowagie.text.pdf.PdfWriter.getInstance(doc, out);
        doc.open();
        for (int p = 1; p <= pages; p++) {
            if (p > 1) doc.newPage();
            doc.add(new com.lowagie.text.Paragraph("Page " + p));
        }
        doc.close();
        return out.toByteArray();
    }

    @Test
    void countsPagesAndRendersAFirstPageThumbnail() throws Exception {
        Path f = dir.resolve("a.pdf");
        Files.write(f, pdf(4));
        PdfInspector.Info info = inspector.inspect(f);
        assertThat(info.pages()).isEqualTo(4);
        assertThat(info.thumbnailPng()).isNotNull();
        assertThat(info.thumbnailPng()[1]).isEqualTo((byte) 'P'); // a PNG
        assertThat(info.thumbnailPng().length).isLessThan(2 * 1024 * 1024);
    }

    @Test
    void aBrokenOrFakePdfNeverFailsTheUploadItJustHasNoThumbnail() throws IOException {
        Path f = dir.resolve("broken.pdf");
        Files.write(f, "%PDF-1.4\nthis is not really a pdf".getBytes());
        PdfInspector.Info info = inspector.inspect(f);
        assertThat(info.thumbnailPng()).isNull();
        assertThat(info.pages()).isNull();
        assertThat(inspector.inspect(dir.resolve("missing.pdf"))).isEqualTo(PdfInspector.Info.NONE);
    }
}
