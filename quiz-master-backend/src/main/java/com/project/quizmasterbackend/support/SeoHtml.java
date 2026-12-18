package com.project.quizmasterbackend.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.regex.Pattern;

/**
 * Builds the search-engine and link-preview tags of a public page (title, description, canonical, Open Graph, Twitter card,
 * JSON-LD) and puts them into the web app's index.html. Pure functions. Every value that came from a user is HTML-escaped
 * for text and attributes; JSON-LD is JSON with "&lt;", "&gt;" and "&amp;" written as unicode escapes, so it can never close
 * the script tag.
 */
public final class SeoHtml {

    public static final int DESCRIPTION_CHARS = 160;

    /** noindex pages (unknown or unavailable) tell crawlers to leave them out. jsonLd is the output of {@link #jsonLd}, or null. */
    public record Meta(String siteName, String title, String description, String canonicalUrl, String imageUrl, String type,
                       boolean noindex, String jsonLd) {
    }

    private static final Pattern TITLE = Pattern.compile("(?is)<title>.*?</title>\\s*");
    private static final Pattern DESCRIPTION = Pattern.compile("(?is)<meta\\s+name=[\"']description[\"'][^>]*>\\s*");
    private static final Pattern CANONICAL = Pattern.compile("(?is)<link\\s+rel=[\"']canonical[\"'][^>]*>\\s*");

    private SeoHtml() {
    }

    /** Text or attribute value: &amp; &lt; &gt; &quot; &#39; escaped. Null is empty. */
    public static String escape(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /** One line of plain text, at most {@link #DESCRIPTION_CHARS} characters (an ellipsis when cut). Null stays null. */
    public static String shorten(String text) {
        if (text == null) return null;
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) return null;
        return t.length() <= DESCRIPTION_CHARS ? t : t.substring(0, DESCRIPTION_CHARS - 1).trim() + "\u2026";
    }

    /** JSON for a script tag of type application/ld+json that cannot break out of it. */
    public static String jsonLd(ObjectMapper mapper, Object value) {
        try {
            return mapper.writeValueAsString(value).replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")
                    .replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write JSON-LD", e);
        }
    }

    /** The tags to put in head. */
    public static String headTags(Meta m) {
        StringBuilder h = new StringBuilder();
        h.append("<title>").append(escape(m.title())).append("</title>\n");
        if (m.description() != null) h.append("<meta name=\"description\" content=\"").append(escape(m.description())).append("\" />\n");
        if (m.noindex()) h.append("<meta name=\"robots\" content=\"noindex\" />\n");
        if (m.canonicalUrl() != null) h.append("<link rel=\"canonical\" href=\"").append(escape(m.canonicalUrl())).append("\" />\n");
        og(h, "og:site_name", m.siteName());
        og(h, "og:type", m.type());
        og(h, "og:title", m.title());
        og(h, "og:description", m.description());
        og(h, "og:url", m.canonicalUrl());
        og(h, "og:image", m.imageUrl());
        h.append("<meta name=\"twitter:card\" content=\"").append(m.imageUrl() == null ? "summary" : "summary_large_image").append("\" />\n");
        twitter(h, "twitter:title", m.title());
        twitter(h, "twitter:description", m.description());
        twitter(h, "twitter:image", m.imageUrl());
        if (m.jsonLd() != null) h.append("<script type=\"application/ld+json\">").append(m.jsonLd()).append("</script>\n");
        return h.toString();
    }

    private static void og(StringBuilder h, String property, String value) {
        if (value != null) h.append("<meta property=\"").append(property).append("\" content=\"").append(escape(value)).append("\" />\n");
    }

    private static void twitter(StringBuilder h, String name, String value) {
        if (value != null) h.append("<meta name=\"").append(name).append("\" content=\"").append(escape(value)).append("\" />\n");
    }

    /** The built index.html with its own title, description and canonical replaced by this page's tags. */
    public static String inject(String indexHtml, Meta m) {
        String html = CANONICAL.matcher(DESCRIPTION.matcher(TITLE.matcher(indexHtml).replaceAll("")).replaceAll("")).replaceAll("");
        int head = html.toLowerCase(java.util.Locale.ROOT).lastIndexOf("</head>");
        String tags = headTags(m);
        if (head < 0) return "<head>\n" + tags + "</head>\n" + html;
        return html.substring(0, head) + tags + html.substring(head);
    }

    /**
     * A small page used when the web app's index.html is not available to the server: the same tags, plus a script that
     * sends a visitor's browser on to the web app (only when the browser is not already on it, so it never loops).
     *
     * @param appBaseUrl the web app's address, for example https://quiz.example
     * @param path       where to continue, for example /quiz/algebra-basics
     */
    public static String minimal(Meta m, String appBaseUrl, String path, ObjectMapper mapper) {
        String origin = jsonString(mapper, appBaseUrl);
        String target = jsonString(mapper, appBaseUrl + path);
        return "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\" />\n"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />\n" + headTags(m)
                + "<script>if (location.origin !== " + origin + ") { location.replace(" + target + "); }</script>\n"
                + "</head>\n<body>\n<noscript><a href=\"" + escape(appBaseUrl + path) + "\">" + escape(m.title()) + "</a></noscript>\n</body>\n</html>\n";
    }

    private static String jsonString(ObjectMapper mapper, String s) {
        return jsonLd(mapper, s);
    }
}
