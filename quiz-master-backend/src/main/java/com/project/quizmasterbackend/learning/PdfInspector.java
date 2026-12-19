package com.project.quizmasterbackend.learning;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;

/**
 * Reads a PDF note with PDFBox: how many pages it has and a small PNG of its first page (the thumbnail). Both are best effort:
 * a file PDFBox cannot open or draw (damaged, password protected, unusual fonts, no graphics support on the server) gives null for
 * what could not be read and the page then shows a generic PDF icon. The document is read from a file with temporary-file buffers,
 * so a 20 MB note is never held in memory whole; only the one rendered page is.
 */
@Component
public class PdfInspector {

    private static final Logger log = LoggerFactory.getLogger(PdfInspector.class);

    static final float TARGET_WIDTH = 360f;
    static final float MAX_HEIGHT = 520f;

    /** pages and thumbnailPng are each null when they could not be read. */
    public record Info(Integer pages, byte[] thumbnailPng) {
        public static final Info NONE = new Info(null, null);
    }

    public Info inspect(Path pdf) {
        Integer pages = null;
        byte[] png = null;
        try (PDDocument doc = Loader.loadPDF(pdf.toFile(), "", null, null, IOUtils.createTempFileOnlyStreamCache())) {
            int n = doc.getNumberOfPages();
            if (n > 0) pages = n;
            if (n > 0) png = thumbnail(doc);
        } catch (Exception | LinkageError e) {
            log.info("PDF note could not be fully read ({}): {}", e.getClass().getSimpleName(), e.getMessage());
        }
        return new Info(pages, png);
    }

    private static byte[] thumbnail(PDDocument doc) {
        try {
            PDPage page = doc.getPage(0);
            float w = Math.max(1f, page.getCropBox().getWidth());
            float h = Math.max(1f, page.getCropBox().getHeight());
            float scale = Math.min(TARGET_WIDTH / w, MAX_HEIGHT / h);
            BufferedImage img = new PDFRenderer(doc).renderImage(0, Math.max(0.05f, Math.min(scale, 2f)), ImageType.RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
            return ImageIO.write(img, "png", out) ? out.toByteArray() : null;
        } catch (Exception | LinkageError e) {
            log.info("PDF thumbnail could not be drawn ({}): {}", e.getClass().getSimpleName(), e.getMessage());
            return null;
        }
    }
}
