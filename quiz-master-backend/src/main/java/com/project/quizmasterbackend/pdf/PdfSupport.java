package com.project.quizmasterbackend.pdf;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.lowagie.text.Chunk;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;

import java.awt.Color;
import java.nio.charset.Charset;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** Small drawing and formatting helpers shared by the result card and the certificate (OpenPDF, standard Helvetica font). */
final class PdfSupport {

    static final Color INDIGO = new Color(0x43, 0x38, 0xCA);
    static final Color INK = new Color(0x1F, 0x29, 0x37);
    static final Color MUTED = new Color(0x6B, 0x72, 0x80);
    static final Color LINE = new Color(0xD1, 0xD5, 0xDB);
    static final Color PANEL = new Color(0xF3, 0xF4, 0xF6);
    static final Color GOOD = new Color(0x04, 0x78, 0x57);
    static final Color BAD = new Color(0xB9, 0x1C, 0x1C);

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT);
    private static final Charset WIN_ANSI = Charset.forName("windows-1252");

    private PdfSupport() {
    }

    static Font font(float size, boolean bold, Color color) {
        Font f = FontFactory.getFont(bold ? FontFactory.HELVETICA_BOLD : FontFactory.HELVETICA, size);
        f.setColor(color);
        return f;
    }

    /** Text the standard font can draw: characters outside Western European text become "?" (they would silently vanish otherwise). */
    static String safe(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        var encoder = WIN_ANSI.newEncoder();
        s.codePoints().forEach(cp -> {
            if (cp < 32 || cp == 127) b.append(' ');
            else if (cp <= 0xFFFF && encoder.canEncode((char) cp)) b.append((char) cp);
            else b.append('?');
        });
        return b.toString().replaceAll("\\s+", " ").trim();
    }

    static String dateTime(Instant at) {
        return at == null ? "-" : DATE_TIME.format(at.atZone(IST)) + " IST";
    }

    static String date(Instant at) {
        return at == null ? "-" : DATE.format(at.atZone(IST));
    }

    static String initials(String name) {
        String n = safe(name);
        if (n.isEmpty()) return "?";
        String[] parts = n.split(" ");
        String first = parts[0].substring(0, 1);
        String last = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (first + last).toUpperCase(Locale.ROOT);
    }

    static String duration(Integer seconds) {
        if (seconds == null) return "-";
        int h = seconds / 3600, m = (seconds % 3600) / 60, s = seconds % 60;
        return h > 0 ? h + " h " + m + " min" : m > 0 ? m + " min " + s + " s" : s + " s";
    }

    /** An image that PDF can embed, or null when the bytes are not a PNG or JPEG OpenPDF can read. */
    static Image image(byte[] bytes) {
        if (bytes == null) return null;
        try {
            return Image.getInstance(bytes);
        } catch (Exception | LinkageError e) {
            return null;
        }
    }

    /** The Quiz Master mark: a rounded indigo square with "QM", drawn as vector graphics (x, y = lower left corner). */
    static void drawQuizMasterMark(PdfContentByte cb, float x, float y, float size) {
        cb.saveState();
        cb.setColorFill(INDIGO);
        cb.roundRectangle(x, y, size, size, size * 0.2f);
        cb.fill();
        cb.restoreState();
        cb.saveState();
        cb.beginText();
        cb.setFontAndSize(FontFactory.getFont(FontFactory.HELVETICA_BOLD).getBaseFont(), size * 0.42f);
        cb.setColorFill(Color.WHITE);
        cb.showTextAligned(Element.ALIGN_CENTER, "QM", x + size / 2, y + size * 0.32f, 0);
        cb.endText();
        cb.restoreState();
    }

    /** A box with the person's initials where a photo would be. */
    static void drawInitialsBox(PdfContentByte cb, float x, float y, float w, float h, String name) {
        cb.saveState();
        cb.setColorFill(PANEL);
        cb.setColorStroke(LINE);
        cb.roundRectangle(x, y, w, h, 6);
        cb.fillStroke();
        cb.restoreState();
        cb.saveState();
        cb.beginText();
        cb.setFontAndSize(FontFactory.getFont(FontFactory.HELVETICA_BOLD).getBaseFont(), Math.min(w, h) * 0.38f);
        cb.setColorFill(MUTED);
        cb.showTextAligned(Element.ALIGN_CENTER, initials(name), x + w / 2, y + h / 2 - Math.min(w, h) * 0.13f, 0);
        cb.endText();
        cb.restoreState();
    }

    /** Draws an image scaled to fit the box (centred), with a thin frame. */
    static void drawFitted(PdfContentByte cb, Image img, float x, float y, float w, float h) throws com.lowagie.text.DocumentException {
        float scale = Math.min(w / img.getWidth(), h / img.getHeight());
        float iw = img.getWidth() * scale, ih = img.getHeight() * scale;
        img.scaleAbsolute(iw, ih);
        img.setAbsolutePosition(x + (w - iw) / 2, y + (h - ih) / 2);
        cb.addImage(img);
    }

    /** A QR code as filled squares (vector, so it stays sharp when printed). x, y = lower left corner; size = side length. */
    static void drawQr(PdfContentByte cb, String text, float x, float y, float size) {
        BitMatrix m = qr(text);
        int n = m.getWidth();
        float cell = size / n;
        cb.saveState();
        cb.setColorFill(Color.BLACK);
        for (int row = 0; row < n; row++) {
            for (int col = 0; col < n; col++) {
                if (m.get(col, row)) cb.rectangle(x + col * cell, y + size - (row + 1) * cell, cell + 0.2f, cell + 0.2f);
            }
        }
        cb.fill();
        cb.restoreState();
    }

    static BitMatrix qr(String text) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, 0);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        try {
            return new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
        } catch (WriterException e) {
            throw new IllegalStateException("Could not build the QR code", e);
        }
    }

    static PdfPCell cell(String text, Font font, int align, Color background) {
        PdfPCell c = new PdfPCell(new Phrase(new Chunk(safe(text), font)));
        c.setBorder(Rectangle.NO_BORDER);
        c.setHorizontalAlignment(align);
        c.setPadding(3);
        if (background != null) c.setBackgroundColor(background);
        return c;
    }
}
