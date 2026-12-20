package com.project.quizmasterbackend.pdf;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Font;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.geom.Rectangle2D;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shapes a Devanagari word the way a text engine does (vowel signs in front of their consonant, half forms and conjuncts joined, marks placed),
 * using the JDK's own layout engine (HarfBuzz) with the Noto Sans Devanagari font files of the application. OpenPDF cannot do this itself, so the
 * PDF code draws the shaped outline of each word and keeps the word's real text next to it (see {@link PdfFonts}).
 * <p>When the JDK cannot load or lay out the font (a server without the needed native libraries, for instance) {@link #shape} returns null
 * once and for all and the caller falls back to plain, unshaped text: a document is never refused because of this.
 */
final class DevanagariShaper {

    private static final Logger log = LoggerFactory.getLogger(DevanagariShaper.class);
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private static final int CACHE = 2000;

    /** The outline of one word at one size, in points: origin at the left end of the baseline, y pointing down (Java2D). */
    record Shaped(Shape outline, float advance, float ascent, float descent, Rectangle2D bounds) {
    }

    private static volatile boolean failed;
    private static volatile Font regular;
    private static volatile Font bold;

    private static final Map<String, Shaped> CACHE_MAP = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Shaped> eldest) {
            return size() > CACHE;
        }
    };

    private DevanagariShaper() {
    }

    /** True until the first time the JDK could not do the job. */
    static boolean available() {
        return !failed;
    }

    static Shaped shape(String word, float size, boolean heavy) {
        if (failed || word == null || word.isEmpty()) return null;
        String key = word + '|' + size + '|' + heavy;
        synchronized (CACHE_MAP) {
            Shaped hit = CACHE_MAP.get(key);
            if (hit != null) return hit;
        }
        try {
            Font f = font(heavy).deriveFont(size);
            TextLayout layout = new TextLayout(word, f, FRC);
            Shape outline = layout.getOutline(null);
            Shaped s = new Shaped(outline, layout.getAdvance(), layout.getAscent(), layout.getDescent(), outline.getBounds2D());
            synchronized (CACHE_MAP) {
                CACHE_MAP.put(key, s);
            }
            return s;
        } catch (Exception | LinkageError e) {
            failed = true;
            log.warn("Devanagari shaping is not available, text is drawn without shaping: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private static Font font(boolean heavy) throws Exception {
        Font f = heavy ? bold : regular;
        if (f != null) return f;
        synchronized (DevanagariShaper.class) {
            if (heavy ? bold == null : regular == null) {
                String file = heavy ? "NotoSansDevanagari-Bold.ttf" : "NotoSansDevanagari-Regular.ttf";
                try (InputStream in = DevanagariShaper.class.getResourceAsStream("/fonts/" + file)) {
                    if (in == null) throw new IllegalStateException("Font file missing: " + file);
                    Font loaded = Font.createFont(Font.TRUETYPE_FONT, in);
                    if (heavy) bold = loaded;
                    else regular = loaded;
                }
            }
            return heavy ? bold : regular;
        }
    }
}
