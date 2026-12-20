package com.project.quizmasterbackend.pdf;

import com.lowagie.text.Chunk;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/**
 * The fonts of every PDF the application makes: Noto Sans (Latin, Greek, Cyrillic, Vietnamese; regular and bold) and Noto Sans Devanagari
 * (Hindi, Marathi, Nepali; regular and bold), both under the SIL Open Font Licence (files and licence texts in {@code resources/fonts}).
 * They are embedded as subsets, so only the letters of a document travel with it. A text is cut into runs and each character is drawn with
 * the first font that has it, so a name such as "Priya प्रिया Sharma" prints in full. A character no font has (for example Chinese) prints
 * as "?" instead of vanishing silently. Text stays real text in the PDF, so it can be selected, searched and read back.
 * <p>OpenPDF does not shape Indic scripts: every Devanagari letter, vowel sign and half-form is the right character in the right order,
 * but joined clusters (conjuncts) are drawn as the font's separate glyphs.
 */
public final class PdfFonts {

    private static final String DIR = "/fonts/";

    private PdfFonts() {
    }

    /** Loaded on first use, once for the whole application (the parsed fonts are read-only; the embedding is tracked per document). */
    private static final class Loaded {
        static final BaseFont LATIN = load("NotoSans-Regular.ttf");
        static final BaseFont LATIN_BOLD = load("NotoSans-Bold.ttf");
        static final BaseFont DEVANAGARI = load("NotoSansDevanagari-Regular.ttf");
        static final BaseFont DEVANAGARI_BOLD = load("NotoSansDevanagari-Bold.ttf");
    }

    private static BaseFont load(String file) {
        try (InputStream in = PdfFonts.class.getResourceAsStream(DIR + file)) {
            if (in == null) throw new IllegalStateException("Font file missing: " + file);
            return BaseFont.createFont(file, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (DocumentException e) {
            throw new IllegalStateException("Font file is not usable: " + file, e);
        }
    }

    /** The Latin font (Noto Sans) of this size and colour; its base font is what widths of plain text are measured with. */
    public static Font font(float size, boolean bold, Color color) {
        Font f = new Font(bold ? Loaded.LATIN_BOLD : Loaded.LATIN, size);
        if (color != null) f.setColor(color);
        return f;
    }

    /** True when the font is one of the bold ones made by {@link #font}. */
    static boolean isBold(Font f) {
        return f != null && f.getBaseFont() == Loaded.LATIN_BOLD;
    }

    /** True when one of the fonts can draw the character. */
    public static boolean supports(int codePoint) {
        return codePoint <= 0xFFFF && (Loaded.LATIN.charExists(codePoint) || Loaded.DEVANAGARI.charExists(codePoint));
    }

    /**
     * Text made fit to print: control characters and runs of white space become one space, a character that no font has becomes "?",
     * and the ends are trimmed.
     */
    public static String clean(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        boolean space = false;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp < 32 || cp == 127 || Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                space = true;
                continue;
            }
            if (space && b.length() > 0) b.append(' ');
            space = false;
            if (cp == 0x200C || cp == 0x200D) b.append((char) cp); // joiners: part of Hindi spelling
            else if (supports(cp)) b.append((char) cp);
            else b.append('?');
        }
        return b.toString();
    }

    /** One size, weight and colour in both scripts; build it once and reuse it for every cell of a long table. */
    public static final class Style {
        private final Font latin;
        private final Font deva;

        private Style(float size, boolean bold, Color color) {
            this.latin = font(size, bold, color);
            this.deva = new Font(bold ? Loaded.DEVANAGARI_BOLD : Loaded.DEVANAGARI, size);
            if (color != null) deva.setColor(color);
        }

        /** The Latin font of the style (for code that measures or draws plain text). */
        public Font latin() {
            return latin;
        }

        /** The text as a phrase of runs, each in the first font that has its characters. Pass user data through {@link #clean} first. */
        public Phrase phrase(String text) {
            Phrase phrase = new Phrase();
            phrase.setFont(latin);
            if (text == null || text.isEmpty()) return phrase;
            StringBuilder run = new StringBuilder();
            Font current = latin;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                Font wanted = current;
                if (!current.getBaseFont().charExists(c)) wanted = current == latin ? deva : latin; // a space or digit keeps the current run
                if (wanted != current && run.length() > 0) {
                    phrase.add(new Chunk(run.toString(), current));
                    run.setLength(0);
                }
                current = wanted;
                run.append(c);
            }
            if (run.length() > 0) phrase.add(new Chunk(run.toString(), current));
            return phrase;
        }
    }

    public static Style style(float size, boolean bold, Color color) {
        return new Style(size, bold, color);
    }

    /** The text as a phrase of runs, each in the first font that has its characters. */
    public static Phrase phrase(String text, float size, boolean bold, Color color) {
        return new Style(size, bold, color).phrase(text);
    }

    /** A phrase in the size, weight and colour of a font made by {@link #font}. */
    public static Phrase phrase(String text, Font like) {
        return phrase(text, like.getSize(), isBold(like), like.getColor());
    }

    /** The width the text takes at the size (all runs together). */
    public static float width(String text, float size, boolean bold) {
        float w = 0;
        for (Object o : phrase(text, size, bold, null).getChunks()) w += ((Chunk) o).getWidthPoint();
        return w;
    }
}
