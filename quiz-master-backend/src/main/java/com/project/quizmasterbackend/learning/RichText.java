package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.dto.MediaView;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Server-side cleaning of the rich text of tutorials and blogs (jsoup safelist). Allowed: headings, paragraphs, lists, links
 * (http, https, mailto or a path on this site; every link gets rel="nofollow noopener noreferrer"), images that come from this site's
 * own media, code and pre, tables, blockquote and basic text styling. Everything else is removed with its content when it can run
 * (script, style, iframe, object, embed, form, svg, math...) and event handlers, style and class attributes are always dropped.
 * Videos are not HTML: they use the item's videoUrl field. Pure functions.
 */
public final class RichText {

    public static final int MAX_CHARS = 200_000;
    static final int WORDS_PER_MINUTE = 200;

    private static final Safelist SAFELIST = Safelist.none()
            .addTags("h1", "h2", "h3", "h4", "h5", "h6", "p", "br", "hr", "div", "span", "ul", "ol", "li", "blockquote", "pre", "code",
                    "strong", "b", "em", "i", "u", "s", "sub", "sup", "mark", "small",
                    "table", "thead", "tbody", "tfoot", "tr", "th", "td", "caption", "figure", "figcaption", "a", "img")
            .addAttributes("a", "href", "title")
            .addAttributes("img", "src", "alt", "title", "width", "height")
            .addAttributes("th", "colspan", "rowspan", "align")
            .addAttributes("td", "colspan", "rowspan", "align")
            .addProtocols("a", "href", "http", "https", "mailto")
            .addProtocols("img", "src", "http", "https")
            .addEnforcedAttribute("a", "rel", "nofollow noopener noreferrer")
            .preserveRelativeLinks(true);

    private static final Pattern DIMENSION = Pattern.compile("^[0-9]{1,4}$");

    private RichText() {
    }

    /** The cleaned HTML ("" for null or blank). {@code siteBaseUrl} lets images from this site's media be recognised by absolute address too. */
    public static String clean(String html, String siteBaseUrl) {
        if (html == null || html.isBlank()) return "";
        String base = siteBaseUrl == null ? "" : siteBaseUrl.replaceAll("/+$", "");
        // jsoup resolves every link against a base address to confirm its scheme, even when relative links are kept as they are
        String cleaned = Jsoup.clean(html, base.isEmpty() ? "https://localhost" : base, SAFELIST, new Document.OutputSettings().prettyPrint(false));
        Document doc = Jsoup.parseBodyFragment(cleaned);
        doc.outputSettings().prettyPrint(false);
        for (Element img : doc.select("img")) {
            String src = img.attr("src");
            if (!ownMedia(src, base)) {
                img.remove();
                continue;
            }
            if (!src.startsWith("/")) img.attr("src", src.substring(base.length()));
            for (String dim : new String[]{"width", "height"}) {
                if (img.hasAttr(dim) && !DIMENSION.matcher(img.attr(dim)).matches()) img.removeAttr(dim);
            }
        }
        for (Element a : doc.select("a[href]")) {
            String href = a.attr("href").trim();
            // a path on this site is fine; "//host" (same scheme, other host) is not
            if (href.startsWith("//") || href.startsWith("\\")) a.removeAttr("href");
        }
        return doc.body().html();
    }

    /** True for an image address inside this site's media library: /api/public/media/{file} (relative, or under the site's own base address). */
    static boolean ownMedia(String src, String siteBaseUrl) {
        if (src == null) return false;
        String s = src.trim();
        if (!siteBaseUrl.isEmpty() && s.toLowerCase(Locale.ROOT).startsWith(siteBaseUrl.toLowerCase(Locale.ROOT) + MediaView.URL_PREFIX)) {
            s = s.substring(siteBaseUrl.length());
        }
        return s.startsWith(MediaView.URL_PREFIX) && s.length() > MediaView.URL_PREFIX.length()
                && s.substring(MediaView.URL_PREFIX.length()).matches("[0-9a-f-]{36}\\.(png|jpg|webp)");
    }

    /** The visible text of some (cleaned) HTML, single-spaced. */
    public static String text(String html) {
        if (html == null || html.isBlank()) return "";
        return Jsoup.parseBodyFragment(html).text().trim();
    }

    /** Minutes to read: 200 words a minute, at least 1; null when there is no text. */
    public static Integer readingMinutes(String html) {
        String t = text(html);
        if (t.isEmpty()) return null;
        int words = t.split("\\s+").length;
        return Math.max(1, (int) Math.ceil(words / (double) WORDS_PER_MINUTE));
    }

    /** First characters of the text as a plain summary (for search-engine descriptions). */
    public static String excerpt(String html, int max) {
        String t = text(html);
        if (t.length() <= max) return t;
        Matcher m = Pattern.compile("\\s+\\S*$").matcher(t.substring(0, max));
        return (m.find() ? t.substring(0, m.start()) : t.substring(0, max)).trim() + "\u2026";
    }
}
