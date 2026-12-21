package com.project.quizmasterbackend.pdf;

import com.lowagie.text.BadElementException;
import com.lowagie.text.Chunk;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfTemplate;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.Color;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The fonts of every PDF the application makes: Noto Sans (Latin, Greek, Cyrillic, Vietnamese; regular and bold) and Noto Sans Devanagari
 * (Hindi, Marathi, Nepali; regular and bold), both under the SIL Open Font Licence (files and licence texts in {@code resources/fonts}).
 * A text is cut into runs and each character is drawn with the first font that has it, so a name such as "Priya प्रिया Sharma" prints in
 * full. A character no font has (for example Chinese) prints as "?" instead of vanishing silently. Latin text is real text, embedded as a
 * font subset.
 * <p>OpenPDF cannot shape Indic scripts (vowel signs before their consonant, half forms, conjuncts). So each Devanagari word is shaped by the
 * JDK's layout engine ({@link DevanagariShaper}) and drawn as a vector outline inside a small template, and the same template carries the
 * word's real text as invisible text (stretched to the shaped width), so the word can still be selected, searched, copied and read back.
 * Inside a {@link Scope} (opened by the code that builds a document) this is on; without a scope, or when the JDK cannot shape, Devanagari is
 * drawn as plain unshaped text of the Devanagari font.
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

    // ---------------------------------------------------------------- per document state

    private record Tpl(PdfTemplate template, float width, float height, float below) {
    }

    /** What belongs to one PdfWriter: the shaped words already drawn into templates (a word used again is the same template). */
    public static final class Context {
        private static final int MAX_TEMPLATES = 4000;
        private final PdfWriter writer;
        private final Map<String, Tpl> templates = new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Tpl> eldest) {
                return size() > MAX_TEMPLATES;
            }
        };

        private Context(PdfWriter writer) {
            this.writer = writer;
        }

        private Tpl token(Style style, String token) {
            String key = "T|" + token + '|' + style.size + '|' + style.bold + '|' + (style.color == null ? "-" : Integer.toHexString(style.color.getRGB()));
            Tpl hit = templates.get(key);
            if (hit != null) return hit;
            Tpl made = style.wordTemplate(this, token);
            templates.put(key, made);
            return made;
        }

        private Tpl template(String word, float size, boolean bold, Color color, DevanagariShaper.Shaped s) {
            String key = word + '|' + size + '|' + bold + '|' + (color == null ? "-" : Integer.toHexString(color.getRGB()));
            Tpl hit = templates.get(key);
            if (hit != null) return hit;
            float width = (float) Math.max(s.advance(), s.bounds().getMaxX());
            float top = (float) Math.max(s.ascent(), -s.bounds().getMinY());
            float below = (float) Math.max(s.descent(), s.bounds().getMaxY());
            PdfTemplate t = writer.getDirectContent().createTemplate(Math.max(width, 0.1f), top + below);
            t.setColorFill(color == null ? Color.BLACK : color);
            PathIterator it = s.outline().getPathIterator(new AffineTransform(1, 0, 0, -1, 0, below));
            float[] c = new float[6];
            float cx = 0, cy = 0;
            while (!it.isDone()) {
                switch (it.currentSegment(c)) {
                    case PathIterator.SEG_MOVETO -> {
                        t.moveTo(c[0], c[1]);
                        cx = c[0];
                        cy = c[1];
                    }
                    case PathIterator.SEG_LINETO -> {
                        t.lineTo(c[0], c[1]);
                        cx = c[0];
                        cy = c[1];
                    }
                    case PathIterator.SEG_QUADTO -> { // TrueType curves are quadratic; PDF has cubic ones
                        t.curveTo(cx + 2f / 3 * (c[0] - cx), cy + 2f / 3 * (c[1] - cy), c[2] + 2f / 3 * (c[0] - c[2]), c[3] + 2f / 3 * (c[1] - c[3]), c[2], c[3]);
                        cx = c[2];
                        cy = c[3];
                    }
                    case PathIterator.SEG_CUBICTO -> {
                        t.curveTo(c[0], c[1], c[2], c[3], c[4], c[5]);
                        cx = c[4];
                        cy = c[5];
                    }
                    default -> t.closePath();
                }
                it.next();
            }
            if (it.getWindingRule() == PathIterator.WIND_EVEN_ODD) t.eoFill();
            else t.fill();
            // the word itself, invisible, as wide as the shaped word: what is selected, searched and copied
            BaseFont bf = bold ? Loaded.DEVANAGARI_BOLD : Loaded.DEVANAGARI;
            float natural = bf.getWidthPoint(word, size);
            t.beginText();
            t.setTextRenderingMode(PdfContentByte.TEXT_RENDER_MODE_INVISIBLE);
            t.setFontAndSize(bf, size);
            if (natural > 0) t.setHorizontalScaling(100f * s.advance() / natural);
            t.setTextMatrix(0, below);
            t.showText(word);
            t.endText();
            Tpl made = new Tpl(t, Math.max(width, 0.1f), top + below, below);
            templates.put(key, made);
            return made;
        }
    }

    private static final ThreadLocal<Context> CURRENT = new ThreadLocal<>();

    /** A context for code that keeps its writer across calls (the streaming report writer) and hands the context to {@link Style#phrase(String, Context)}. */
    public static Context context(PdfWriter writer) {
        return new Context(writer);
    }

    /** Makes the writer's context the current one of this thread until closed. Nested use for the same writer joins the outer scope. */
    public static Scope open(PdfWriter writer) {
        Context cur = CURRENT.get();
        if (cur != null && cur.writer == writer) return new Scope(null, false);
        CURRENT.set(new Context(writer));
        return new Scope(cur, true);
    }

    /** Close it in a finally block (try-with-resources). */
    public static final class Scope implements AutoCloseable {
        private final Context previous;
        private final boolean installed;

        private Scope(Context previous, boolean installed) {
            this.previous = previous;
            this.installed = installed;
        }

        @Override
        public void close() {
            if (!installed) return;
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    // ---------------------------------------------------------------- runs

    /** A piece of a line: real text in one font, or a shaped Devanagari word in a template. */
    public record Run(String text, Font font, PdfTemplate template, float width, float below, float height) {
    }

    /** One size, weight and colour in both scripts; build it once and reuse it for every cell of a long table. */
    public static final class Style {
        private final Font latin;
        private final Font deva;
        private final float size;
        private final boolean bold;
        private final Color color;

        private Style(float size, boolean bold, Color color) {
            this.size = size;
            this.bold = bold;
            this.color = color;
            this.latin = font(size, bold, color);
            this.deva = new Font(bold ? Loaded.DEVANAGARI_BOLD : Loaded.DEVANAGARI, size);
            if (color != null) deva.setColor(color);
        }

        /** The Latin font of the style (for code that measures or draws plain text). */
        public Font latin() {
            return latin;
        }

        /** The text as runs: each character in the first font that has it, Devanagari words shaped when the context allows. */
        public List<Run> runs(String text, Context ctx) {
            return runs(text, ctx, true);
        }

        /** With {@code build} false only the widths are right (no template is made): for measuring. */
        List<Run> runs(String text, Context ctx, boolean build) {
            List<Run> out = new ArrayList<>();
            if (text == null || text.isEmpty()) return out;
            StringBuilder run = new StringBuilder();
            Font current = latin;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                Font wanted = current;
                if (!current.getBaseFont().charExists(c)) wanted = current == latin ? deva : latin; // a space or digit keeps the current run
                if (wanted != current && run.length() > 0) {
                    flush(out, run.toString(), current, ctx, build);
                    run.setLength(0);
                }
                current = wanted;
                run.append(c);
            }
            if (run.length() > 0) flush(out, run.toString(), current, ctx, build);
            return out;
        }

        private void flush(List<Run> out, String text, Font font, Context ctx, boolean build) {
            if (font == latin || ctx == null || !DevanagariShaper.available()) {
                out.add(plain(text, font));
                return;
            }
            int start = 0;
            while (start < text.length()) {
                boolean space = Character.isWhitespace(text.charAt(start));
                int end = start;
                while (end < text.length() && Character.isWhitespace(text.charAt(end)) == space) end++;
                String token = text.substring(start, end);
                start = end;
                DevanagariShaper.Shaped s = space ? null : DevanagariShaper.shape(token, size, bold);
                if (s == null) {
                    out.add(plain(token, space ? latin : font));
                } else {
                    if (build) {
                        Tpl t = ctx.template(token, size, bold, color, s);
                        out.add(new Run(token, font, t.template(), t.width(), t.below(), t.height()));
                    } else {
                        out.add(new Run(token, font, null, (float) Math.max(s.advance(), s.bounds().getMaxX()), 0, 0));
                    }
                }
            }
        }

        private Run plain(String text, Font font) {
            return new Run(text, font, null, font.getBaseFont().getWidthPoint(text, size), 0, 0);
        }

        /** The text as a phrase of runs (the current scope's context decides whether Devanagari is shaped). */
        public Phrase phrase(String text) {
            return phrase(text, CURRENT.get());
        }

        /**
         * The text as a phrase. A text without shaped Devanagari is plain chunks of text. A text with it becomes one image chunk per word (each
         * word, Latin ones too, carries its own real text), because OpenPDF writes image chunks before the text chunks of a line, so only
         * all-image lines keep the reading order of the words. Words still wrap at the places between them.
         */
        public Phrase phrase(String text, Context ctx) {
            Phrase phrase = new Phrase();
            phrase.setFont(latin);
            boolean shaped = false;
            for (Run r : runs(text, ctx, false)) shaped |= r.font() != latin && ctx != null && DevanagariShaper.available();
            if (!shaped) {
                for (Run r : runs(text, ctx, false)) phrase.add(new Chunk(r.text(), r.font()));
                return phrase;
            }
            int i = 0;
            while (i < text.length()) {
                int j = i;
                while (j < text.length() && !Character.isWhitespace(text.charAt(j))) j++;
                while (j < text.length() && Character.isWhitespace(text.charAt(j))) j++;
                String token = text.substring(i, j);
                i = j;
                try {
                    Tpl t = ctx.token(this, token);
                    phrase.add(new Chunk(Image.getInstance(t.template()), 0, -t.below(), false));
                } catch (BadElementException e) {
                    phrase.add(new Chunk(token, latin));
                }
            }
            return phrase;
        }

        /** The word with its trailing space as one template: Latin as text, Devanagari shaped, both with their real text. */
        private Tpl wordTemplate(Context ctx, String token) {
            List<Run> runs = runs(token, ctx, true);
            float width = 0;
            float asc = latin.getBaseFont().getFontDescriptor(BaseFont.ASCENT, size);
            float below = -latin.getBaseFont().getFontDescriptor(BaseFont.DESCENT, size);
            for (Run r : runs) {
                width += r.width();
                if (r.template() != null) {
                    asc = Math.max(asc, r.height() - r.below());
                    below = Math.max(below, r.below());
                }
            }
            PdfTemplate t = ctx.writer.getDirectContent().createTemplate(Math.max(width, 0.1f), asc + below);
            drawRuns(t, runs, 0, below, size, color);
            return new Tpl(t, Math.max(width, 0.1f), asc + below, below);
        }
    }

    /** The runs on a baseline: Latin as text, Devanagari words as their templates. */
    private static void drawRuns(PdfContentByte cb, List<Run> runs, float x, float baseline, float size, Color color) {
        float px = x;
        for (Run r : runs) {
            if (r.template() != null) {
                cb.addTemplate(r.template(), px, baseline - r.below());
            } else if (!r.text().isEmpty()) {
                cb.beginText();
                cb.setFontAndSize(r.font().getBaseFont(), size);
                if (color != null) cb.setColorFill(color);
                cb.setTextMatrix(px, baseline);
                cb.showText(r.text());
                cb.endText();
            }
            px += r.width();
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
        for (Run r : new Style(size, bold, null).runs(text, CURRENT.get(), false)) w += r.width();
        return w;
    }

    /**
     * One line of text at (x, y) on the baseline, aligned to x ({@code Element.ALIGN_LEFT}, {@code ALIGN_CENTER} or {@code ALIGN_RIGHT}),
     * turned by {@code rotation} degrees around (x, y). Latin runs are drawn as text, shaped Devanagari words as their templates.
     */
    public static void drawLine(PdfContentByte cb, int align, String text, float size, boolean bold, Color color, float x, float y, float rotation) {
        try (Scope ignored = open(cb.getPdfWriter())) {
            List<Run> runs = new Style(size, bold, color).runs(text, CURRENT.get());
            float total = 0;
            for (Run r : runs) total += r.width();
            float px = align == 1 ? -total / 2 : align == 2 ? -total : 0; // Element.ALIGN_CENTER = 1, ALIGN_RIGHT = 2
            double a = Math.toRadians(rotation);
            cb.saveState();
            cb.concatCTM((float) Math.cos(a), (float) Math.sin(a), (float) -Math.sin(a), (float) Math.cos(a), x, y);
            drawRuns(cb, runs, px, 0, size, color);
            cb.restoreState();
        }
    }
}
