package com.project.quizmasterbackend.pdf;

import com.lowagie.text.Document;
import com.lowagie.text.PageSize;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 14c: Hindi must be drawn in the right visual order (vowel signs before their consonant, joined conjuncts), not just be the right
 * characters. The page is drawn by PDFBox, a renderer that is not the one that wrote the file, and compared with the same word shaped by the
 * JDK's layout engine on a plain image. The same word is also read back as text, which must still be the logical string.
 */
class DevanagariShapingTest {

    static final float SIZE = 40f;
    static final int DPI = 144; // two pixels per point

    static Font notoDevanagari() throws Exception {
        try (InputStream in = DevanagariShapingTest.class.getResourceAsStream("/fonts/NotoSansDevanagari-Regular.ttf")) {
            return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(SIZE);
        }
    }

    /** A one page PDF with the word drawn at (50, 100) on a 300 x 160 point page. */
    static byte[] page(String word, boolean shaped) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(new com.lowagie.text.Rectangle(300, 160));
        PdfWriter w = PdfWriter.getInstance(doc, out);
        doc.open();
        if (shaped) {
            PdfFonts.drawLine(w.getDirectContent(), 0, word, SIZE, false, Color.BLACK, 50, 60, 0);
        } else { // what OpenPDF does by itself: the right letters in order, no shaping
            com.lowagie.text.pdf.ColumnText.showTextAligned(w.getDirectContent(), 0, PdfFonts.style(SIZE, false, Color.BLACK).phrase(word, null), 50, 60, 0);
        }
        doc.close();
        return out.toByteArray();
    }

    static boolean[][] ink(BufferedImage img) {
        boolean[][] m = new boolean[img.getHeight()][img.getWidth()];
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                Color c = new Color(img.getRGB(x, y));
                m[y][x] = (c.getRed() + c.getGreen() + c.getBlue()) / 3 < 140;
            }
        }
        return m;
    }

    static BufferedImage renderPdf(byte[] pdf) throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return new PDFRenderer(doc).renderImageWithDPI(0, DPI);
        }
    }

    /** The word shaped by Java2D, its baseline at the same place as in the PDF (x 50, 60 points above the bottom of a 160 point page). */
    static BufferedImage reference(String word) throws Exception {
        BufferedImage img = new BufferedImage(600 * DPI / 144, 320 * DPI / 144, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.scale(DPI / 72.0, DPI / 72.0);
        g.setColor(Color.BLACK);
        TextLayout layout = new TextLayout(word, notoDevanagari(), new FontRenderContext(null, true, true));
        g.fill(layout.getOutline(java.awt.geom.AffineTransform.getTranslateInstance(50, 160 - 60)));
        g.dispose();
        return img;
    }

    /** Share of the ink of either picture that the two have in common. */
    static double overlap(boolean[][] a, boolean[][] b) {
        long both = 0, either = 0;
        for (int y = 0; y < Math.min(a.length, b.length); y++) {
            for (int x = 0; x < Math.min(a[y].length, b[y].length); x++) {
                if (a[y][x] && b[y][x]) both++;
                if (a[y][x] || b[y][x]) either++;
            }
        }
        return either == 0 ? 0 : (double) both / either;
    }

    @Test
    void shapedHindiLooksLikeTheSameWordShapedByJava2D() throws Exception {
        for (String word : new String[]{"प्रिया", "शर्मा", "क्षत्रिय", "विद्यार्थी", "किताब", "हिंदी प्रश्नोत्तरी"}) {
            boolean[][] pdf = ink(renderPdf(page(word, true)));
            boolean[][] ref = ink(reference(word));
            assertThat(overlap(pdf, ref)).as("shaped %s", word).isGreaterThan(0.80);
        }
    }

    @Test
    void theImageComparisonCatchesUnshapedText() throws Exception {
        // the control: the same word drawn as plain text by the PDF library (without the shaping scope) does not match
        boolean[][] ref = ink(reference("प्रिया"));
        boolean[][] plain = ink(renderPdf(page("प्रिया", false)));
        boolean[][] shaped = ink(renderPdf(page("प्रिया", true)));
        assertThat(overlap(shaped, ref)).isGreaterThan(overlap(plain, ref) + 0.2);
    }

    @Test
    void shapedWordsStaySelectableAndSearchable() throws Exception {
        String word = "क्षत्रिय प्रिया";
        String text = UnicodePdfTest.extract(page(word, true));
        assertThat(text).contains(UnicodePdfTest.nfc(word));
    }

    @Test
    void shapedWordInATableCellIsAnImageOfTheWordWithItsTextBehindIt() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4);
        PdfWriter w = PdfWriter.getInstance(doc, out);
        doc.open();
        PdfFonts.Context ctx = PdfFonts.context(w);
        PdfFonts.Style style = PdfFonts.style(11, false, Color.BLACK);
        PdfPTable t = new PdfPTable(2);
        t.addCell(new PdfPCell(style.phrase("Priya Sharma", ctx)));
        t.addCell(new PdfPCell(style.phrase("प्रिया शर्मा", ctx)));
        doc.add(t);
        doc.close();
        String text = UnicodePdfTest.extract(out.toByteArray());
        assertThat(text).contains("Priya Sharma").contains(UnicodePdfTest.nfc("प्रिया शर्मा"));
        BufferedImage img = renderPdf(out.toByteArray());
        boolean[][] m = ink(img);
        long ink = 0;
        for (boolean[] row : m) for (boolean b : row) if (b) ink++;
        assertThat(ink).as("something was drawn").isGreaterThan(200);
    }

    @Test
    void whenShapingIsOffTheWordIsStillThereAsPlainText() throws Exception {
        String text = UnicodePdfTest.extract(page("प्रिया", false));
        assertThat(text).contains(UnicodePdfTest.nfc("प्रिया"));
    }

    @Test
    void aLongMixedNameWrapsBetweenWordsInANarrowCellAndKeepsItsReadingOrder() throws Exception {
        String name = "Priya प्रिया Sharma क्षत्रिय विद्यार्थी बहुत लंबा नाम";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4);
        PdfWriter w = PdfWriter.getInstance(doc, out);
        doc.open();
        PdfPTable t = new PdfPTable(1);
        t.setTotalWidth(90);
        t.setLockedWidth(true);
        t.addCell(new PdfPCell(PdfFonts.style(11, false, Color.BLACK).phrase(name, PdfFonts.context(w))));
        doc.add(t);
        doc.close();
        assertThat(UnicodePdfTest.extract(out.toByteArray())).contains(UnicodePdfTest.nfc(name));
        boolean[][] m = ink(renderPdf(out.toByteArray()));
        int rows = 0;
        for (boolean[] row : m) {
            boolean any = false;
            for (boolean b : row) any |= b;
            if (any) rows++;
        }
        assertThat(rows).as("several lines of ink, the name did not run out of the cell on one line").isGreaterThan(40);
    }
}
