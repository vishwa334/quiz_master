package com.project.quizmasterbackend.email;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks an edited template before it is saved or previewed: size limits, only the placeholders the template is sent with, well-formed
 * {{placeholders}}, and HTML that cannot run code (no script, frames, forms, event handlers, style blocks; links only http, https,
 * mailto, #, or a placeholder). Pure: returns one message per field.
 */
public final class EmailTemplateGuard {

    public static final int MAX_SUBJECT = 300;
    public static final int MAX_HTML = 50_000;
    public static final int MAX_TEXT = 20_000;

    private static final Pattern BANNED_TAG = Pattern.compile(
            "<\\s*/?\\s*(script|iframe|frame|frameset|object|embed|applet|base|meta|link|form|input|button|textarea|select|option|style|svg|math|template|title|head|html|body)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern EVENT_HANDLER = Pattern.compile("[\\s\"'/]on[a-z]{2,}\\s*=", Pattern.CASE_INSENSITIVE);
    private static final Pattern URL_ATTRIBUTE = Pattern.compile("\\b(href|src|action|formaction|background|poster|xlink:href)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", Pattern.CASE_INSENSITIVE);
    private static final Pattern SAFE_URL = Pattern.compile("^(https?://|mailto:|#|\\{\\{)", Pattern.CASE_INSENSITIVE);
    private static final Pattern STYLE_ATTRIBUTE_DANGER = Pattern.compile("expression\\s*\\(|javascript\\s*:|vbscript\\s*:|url\\s*\\(\\s*['\"]?\\s*(javascript|vbscript|data)", Pattern.CASE_INSENSITIVE);

    private EmailTemplateGuard() {
    }

    /** @return field name (subject, html, text) to message; empty when the template is acceptable */
    public static Map<String, String> check(String subject, String html, String text, Set<String> allowed) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (subject == null || subject.isBlank()) errors.put("subject", "The subject is required");
        else if (subject.length() > MAX_SUBJECT) errors.put("subject", "The subject can have at most " + MAX_SUBJECT + " characters");
        if (html == null || html.isBlank()) errors.put("html", "The email body (HTML) is required");
        else if (html.length() > MAX_HTML) errors.put("html", "The HTML body can have at most " + MAX_HTML + " characters");
        if (text == null || text.isBlank()) errors.put("text", "The plain-text body is required");
        else if (text.length() > MAX_TEXT) errors.put("text", "The text body can have at most " + MAX_TEXT + " characters");

        placeholders("subject", subject, allowed, errors);
        placeholders("html", html, allowed, errors);
        placeholders("text", text, allowed, errors);

        if (html != null && !errors.containsKey("html")) {
            String unsafe = unsafeHtml(html);
            if (unsafe != null) errors.put("html", unsafe);
        }
        if (subject != null && subject.contains("<")) errors.putIfAbsent("subject", "The subject is plain text: leave out HTML tags");
        return errors;
    }

    private static void placeholders(String field, String value, Set<String> allowed, Map<String, String> errors) {
        if (value == null || errors.containsKey(field)) return;
        for (String name : EmailTemplates.placeholdersIn(value)) {
            if (!allowed.contains(name)) {
                errors.put(field, "Unknown placeholder {{" + name + "}}. You can use: " + String.join(", ", allowed.stream().map(n -> "{{" + n + "}}").toList()));
                return;
            }
        }
        if (EmailTemplates.hasMalformedPlaceholder(value)) {
            errors.put(field, "A placeholder is not written correctly. Use {{name}} with two curly brackets on each side.");
        }
    }

    /** A message when the HTML could run code or load something outside the email, else null. */
    static String unsafeHtml(String html) {
        Matcher tag = BANNED_TAG.matcher(html);
        if (tag.find()) return "The tag <" + tag.group(1).toLowerCase(Locale.ROOT) + "> is not allowed in an email";
        if (EVENT_HANDLER.matcher(html).find()) return "Event attributes such as onclick are not allowed in an email";
        Matcher url = URL_ATTRIBUTE.matcher(html);
        while (url.find()) {
            String value = url.group(2) != null ? url.group(2) : url.group(3) != null ? url.group(3) : url.group(4);
            if (!SAFE_URL.matcher(value.trim()).find()) {
                return "Links and images must start with https://, http://, mailto: or be a {{placeholder}}";
            }
        }
        if (STYLE_ATTRIBUTE_DANGER.matcher(html).find()) return "Scripts and script links are not allowed in styles";
        return null;
    }
}
