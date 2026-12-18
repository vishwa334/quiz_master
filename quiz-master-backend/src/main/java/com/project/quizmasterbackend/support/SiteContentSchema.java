package com.project.quizmasterbackend.support;

import com.fasterxml.jackson.databind.JsonNode;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The one place that says which public pages and sections exist, which fields each section may hold, their types and
 * their maximum lengths. Admin edits are validated against it; anything not listed here is rejected.
 * <p>
 * Field types: TEXT (short plain text), LONGTEXT (plain text, newlines allowed), IMAGE (media storage key or empty),
 * LINK (relative path starting with "/", or an https:// URL, or empty), BOOLEAN, LIST (array of small objects).
 * Text is plain text only: a "&lt;" followed by a letter, "/", "!" or "?" is rejected, so no HTML or script can be stored.
 * Every section also has a required boolean field "visible". All other fields are optional (absent = empty).
 */
public final class SiteContentSchema {

    public enum Type { TEXT, LONGTEXT, IMAGE, LINK, BOOLEAN, LIST }

    /** @param max max characters (TEXT, LONGTEXT, IMAGE, LINK) or max items (LIST); ignored for BOOLEAN */
    public record Field(String name, Type type, int max, List<Field> itemFields) {
    }

    public record Section(String name, List<Field> fields) {
    }

    public static final int IMAGE_KEY_MAX = 200;
    public static final int LINK_MAX = 500;
    /** Whole-section cap on the JSON text (legal pages are the longest). */
    public static final int MAX_JSON_CHARS = 200_000;

    private static final Map<String, Map<String, Section>> PAGES = new LinkedHashMap<>();

    static {
        // ---- home
        page("home",
                section("hero",
                        text("headline", 120), longtext("subheadline", 400), image("image"),
                        list("ctas", 4, text("label", 40), link("link"))),
                section("audiences",
                        text("title", 120), longtext("subtitle", 300),
                        list("items", 6, text("title", 60), longtext("text", 300), image("image"),
                                text("linkLabel", 40), link("link"))),
                section("subjects",
                        text("heading", 120), longtext("intro", 300),
                        list("items", 12, text("title", 60), longtext("description", 300), image("image"))),
                section("how_it_works",
                        text("title", 120), longtext("subtitle", 300),
                        list("steps", 6, text("title", 80), longtext("text", 300), image("image"))),
                section("features",
                        text("title", 120), longtext("subtitle", 300),
                        list("items", 12, text("title", 80), longtext("text", 300), bool("comingSoon"), image("image"))),
                section("faq",
                        text("heading", 120),
                        list("items", 12, text("question", 200), longtext("answer", 1000))),
                section("cta",
                        text("headline", 120), longtext("text", 300), text("buttonLabel", 40), link("buttonLink")),
                section("footer",
                        longtext("tagline", 200), text("copyright", 120),
                        list("links", 12, text("label", 40), link("link"))));
        // ---- about
        page("about", section("main",
                text("title", 120), longtext("intro", 600), image("image"),
                list("sections", 8, text("heading", 120), longtext("text", 1500))));
        // ---- pricing
        page("pricing", section("main",
                text("title", 120), longtext("subtitle", 400), longtext("note", 400),
                list("plans", 6, text("name", 60), text("priceLabel", 60), longtext("description", 300),
                        longtext("features", 600), text("ctaLabel", 40), link("ctaLink"), bool("highlighted"))));
        // ---- contact
        page("contact", section("main",
                text("title", 120), longtext("intro", 600), text("email", 120), text("phone", 40),
                longtext("address", 300), text("hours", 120), longtext("formNotice", 300)));
        // ---- legal pages share one shape
        for (String legal : List.of("terms", "privacy", "refund")) {
            page(legal, section("main",
                    text("title", 120), longtext("notice", 300), text("lastUpdated", 20),
                    list("sections", 30, text("heading", 120), longtext("text", 5000))));
        }
        // ---- become a creator
        page("become_creator", section("main",
                text("title", 120), longtext("intro", 600), image("image"),
                list("benefits", 8, text("title", 80), longtext("text", 300)),
                text("ctaLabel", 40), link("ctaLink"), longtext("comingSoonNote", 300)));
        // ---- college registration
        page("college_registration", section("intro",
                text("title", 120), longtext("intro", 600), longtext("notice", 300), longtext("successMessage", 300),
                image("image")));
    }

    private SiteContentSchema() {
    }

    // ------------------------------------------------------------------ registry lookups

    public static List<String> pages() {
        return List.copyOf(PAGES.keySet());
    }

    public static boolean hasPage(String page) {
        return page != null && PAGES.containsKey(page);
    }

    /** Section names of a page in display order; empty for an unknown page. */
    public static List<String> sections(String page) {
        Map<String, Section> s = PAGES.get(page);
        return s == null ? List.of() : List.copyOf(s.keySet());
    }

    public static boolean hasSection(String page, String section) {
        Map<String, Section> s = page == null ? null : PAGES.get(page);
        return s != null && section != null && s.containsKey(section);
    }

    // ------------------------------------------------------------------ validation

    /**
     * Checks a section's content. Returns field path to message ("headline", "ctas[1].link"); empty means valid.
     *
     * @param imageExists tells whether a media storage key exists in the media library
     */
    public static Map<String, String> validate(String page, String section, JsonNode content, Predicate<String> imageExists) {
        Section def = hasSection(page, section) ? PAGES.get(page).get(section) : null;
        if (def == null) return Map.of("section", "Unknown page or section");
        Map<String, String> errors = new LinkedHashMap<>();
        if (content == null || !content.isObject()) {
            return Map.of("content", "Content must be a JSON object");
        }
        if (content.toString().length() > MAX_JSON_CHARS) {
            return Map.of("content", "Content is too large");
        }
        JsonNode visible = content.get("visible");
        if (visible == null) errors.put("visible", "Required");
        else if (!visible.isBoolean()) errors.put("visible", "Must be true or false");
        checkObject(content, def.fields(), "", errors, imageExists, true);
        return errors;
    }

    /** Throws nothing; the service turns a non-empty result into a FieldValidationException. */
    private static void checkObject(JsonNode obj, List<Field> fields, String prefix, Map<String, String> errors,
                                    Predicate<String> imageExists, boolean topLevel) {
        Map<String, Field> byName = new LinkedHashMap<>();
        for (Field f : fields) byName.put(f.name(), f);
        for (Iterator<Map.Entry<String, JsonNode>> it = obj.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            String key = e.getKey();
            String path = prefix + key;
            if (topLevel && key.equals("visible")) continue;
            Field f = byName.get(key);
            if (f == null) {
                errors.put(path, "Unknown field");
                continue;
            }
            checkValue(f, e.getValue(), path, errors, imageExists);
        }
    }

    private static void checkValue(Field f, JsonNode v, String path, Map<String, String> errors, Predicate<String> imageExists) {
        switch (f.type()) {
            case BOOLEAN -> {
                if (!v.isBoolean()) errors.put(path, "Must be true or false");
            }
            case TEXT, LONGTEXT -> {
                if (!v.isTextual()) {
                    errors.put(path, "Must be text");
                    return;
                }
                String s = v.asText();
                if (s.length() > f.max()) errors.put(path, "Must be at most " + f.max() + " characters");
                else if (containsHtml(s)) errors.put(path, "HTML is not allowed; use plain text");
                else if (hasControlChars(s, f.type() == Type.LONGTEXT)) errors.put(path, "Contains invalid characters");
            }
            case LINK -> {
                if (!v.isTextual()) {
                    errors.put(path, "Must be text");
                    return;
                }
                String s = v.asText();
                if (!s.isEmpty() && !isValidLink(s)) errors.put(path, "Must be a relative path starting with / or an https:// link");
            }
            case IMAGE -> {
                if (!v.isTextual()) {
                    errors.put(path, "Must be a media key or empty");
                    return;
                }
                String s = v.asText();
                if (!s.isEmpty() && (s.length() > IMAGE_KEY_MAX || imageExists == null || !imageExists.test(s))) {
                    errors.put(path, "Unknown image; upload it to the media library first");
                }
            }
            case LIST -> {
                if (!v.isArray()) {
                    errors.put(path, "Must be a list");
                    return;
                }
                if (v.size() > f.max()) {
                    errors.put(path, "At most " + f.max() + " items");
                    return;
                }
                for (int i = 0; i < v.size(); i++) {
                    JsonNode item = v.get(i);
                    String itemPath = path + "[" + i + "]";
                    if (!item.isObject()) {
                        errors.put(itemPath, "Must be an object");
                        continue;
                    }
                    checkObject(item, f.itemFields(), itemPath + ".", errors, imageExists, false);
                }
            }
        }
    }

    /** "&lt;" followed by a letter, "/", "!" or "?" would start a tag, comment or processing instruction. */
    static boolean containsHtml(String s) {
        for (int i = 0; i + 1 < s.length(); i++) {
            if (s.charAt(i) == '<') {
                char n = s.charAt(i + 1);
                if (Character.isLetter(n) || n == '/' || n == '!' || n == '?') return true;
            }
        }
        return false;
    }

    private static boolean hasControlChars(String s, boolean allowNewlines) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isISOControl(c) && !(allowNewlines && (c == '\n' || c == '\r' || c == '\t'))) return true;
        }
        return false;
    }

    /** Relative path ("/pricing", not "//host" or "/\\host") or an https:// URL with a host. */
    static boolean isValidLink(String s) {
        if (s.length() > LINK_MAX) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c <= ' ' || c == '\\' || c == '<' || c == '>' || c == '"' || c == '\'' || Character.isISOControl(c)) return false;
        }
        if (s.startsWith("/")) return !s.startsWith("//");
        if (s.regionMatches(true, 0, "https://", 0, 8)) {
            try {
                URI u = new URI(s);
                return "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null && !u.getHost().isBlank();
            } catch (Exception ex) {
                return false;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ builders

    private static void page(String name, Section... sections) {
        Map<String, Section> m = new LinkedHashMap<>();
        for (Section s : sections) m.put(s.name(), s);
        PAGES.put(name, Collections.unmodifiableMap(m));
    }

    private static Section section(String name, Field... fields) {
        return new Section(name, List.of(fields));
    }

    private static Field text(String name, int max) {
        return new Field(name, Type.TEXT, max, List.of());
    }

    private static Field longtext(String name, int max) {
        return new Field(name, Type.LONGTEXT, max, List.of());
    }

    private static Field image(String name) {
        return new Field(name, Type.IMAGE, IMAGE_KEY_MAX, List.of());
    }

    private static Field link(String name) {
        return new Field(name, Type.LINK, LINK_MAX, List.of());
    }

    private static Field bool(String name) {
        return new Field(name, Type.BOOLEAN, 0, List.of());
    }

    private static Field list(String name, int maxItems, Field... itemFields) {
        return new Field(name, Type.LIST, maxItems, List.of(itemFields));
    }

    /** For tests and the service: all fields of a section (without "visible"). */
    public static List<Field> fields(String page, String section) {
        return hasSection(page, section) ? PAGES.get(page).get(section).fields() : new ArrayList<>();
    }
}
