package com.project.quizmasterbackend.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders templates/email/&lt;name&gt;.txt (first line "Subject: ...", blank line, body) and &lt;name&gt;.html wrapped in
 * _layout.html. Placeholders are {{name}}. In the HTML every variable is HTML-escaped; in the text body and the
 * subject variables are inserted as they are (line breaks removed from the subject). Substitution is a single pass,
 * so a value that itself contains "{{x}}" is never expanded again. A placeholder without a value fails fast.
 */
@Component
public class EmailTemplates {

    public record Rendered(String subject, String text, String html) {
    }

    private static final Logger log = LoggerFactory.getLogger(EmailTemplates.class);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z][A-Za-z0-9_]*)\\s*}}");
    private static final Pattern LAYOUT_TOKEN = Pattern.compile("\\{\\{\\{content}}}|\\{\\{title}}");
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]*");

    private final Map<String, String> cache = new ConcurrentHashMap<>();

    /** The three editable parts of a template: subject, HTML content block and plain-text body (no "Subject:" line). */
    public record Parts(String subject, String html, String text) {
    }

    private EmailTemplateOverrides overrides;

    @Autowired(required = false)
    public void setOverrides(EmailTemplateOverrides overrides) {
        this.overrides = overrides;
    }

    public Rendered render(String template, Map<String, String> variables) {
        checkName(template);
        Parts builtIn = builtIn(template);
        Parts custom = overrides == null ? null : overrides.find(template).orElse(null);
        if (custom != null) {
            try {
                return renderParts(custom, variables);
            } catch (IllegalArgumentException e) {
                // A saved template must never break the action that sends it: use the built-in text instead.
                log.warn("Edited email template {} could not be used ({}); the built-in template was used", template, e.getMessage());
            }
        }
        return renderParts(builtIn, variables);
    }

    /** Renders any set of parts with the shared layout (previews of unsaved edits use this). */
    public Rendered renderParts(Parts parts, Map<String, String> variables) {
        String layout = load("_layout.html");
        String subject = singleLine(substitute(parts.subject(), variables, false));
        String text = substitute(parts.text().replace("\r\n", "\n"), variables, false).stripTrailing() + "\n";
        String html = wrap(layout, subject, substitute(parts.html(), variables, true));
        return new Rendered(subject, text, html);
    }

    /** The template as shipped in templates/email (what "reset to default" returns to). */
    public Parts builtIn(String template) {
        checkName(template);
        String txt = load(template + ".txt");
        String htmlBody = load(template + ".html");
        String subjectTemplate = "Quiz Master";
        String textTemplate = txt.replace("\r\n", "\n");
        if (textTemplate.startsWith("Subject:")) {
            int nl = textTemplate.indexOf('\n');
            subjectTemplate = (nl < 0 ? textTemplate : textTemplate.substring(0, nl)).substring("Subject:".length()).trim();
            textTemplate = nl < 0 ? "" : textTemplate.substring(nl + 1).stripLeading();
        }
        return new Parts(subjectTemplate, htmlBody, textTemplate);
    }

    /** The {{names}} used in a piece of template text, in order of first use. */
    public static java.util.Set<String> placeholdersIn(String text) {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        Matcher m = PLACEHOLDER.matcher(text == null ? "" : text);
        while (m.find()) names.add(m.group(1));
        return names;
    }

    /** True when the text has "{{" or "}}" left over once every well-formed {{name}} is removed (a typo such as {{name} or {{{name}}}). */
    public static boolean hasMalformedPlaceholder(String text) {
        String rest = PLACEHOLDER.matcher(text == null ? "" : text).replaceAll("");
        return rest.contains("{{") || rest.contains("}}");
    }

    private static void checkName(String template) {
        if (template == null || !NAME.matcher(template).matches()) {
            throw new IllegalArgumentException("Invalid email template name");
        }
    }

    private static String wrap(String layout, String subject, String content) {
        String title = escapeHtml(subject);
        Matcher m = LAYOUT_TOKEN.matcher(layout);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement(m.group().equals("{{title}}") ? title : content));
        }
        m.appendTail(out);
        return out.toString();
    }

    static String substitute(String template, Map<String, String> variables, boolean escape) {
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = variables.get(m.group(1));
            if (value == null) throw new IllegalArgumentException("Email template variable missing: " + m.group(1));
            m.appendReplacement(out, Matcher.quoteReplacement(escape ? escapeHtml(value) : value));
        }
        m.appendTail(out);
        return out.toString();
    }

    public static String escapeHtml(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                default -> b.append(c);
            }
        }
        return b.toString();
    }

    private static String singleLine(String s) {
        return s.replaceAll("[\\r\\n]+", " ").trim();
    }

    private String load(String file) {
        return cache.computeIfAbsent(file, f -> {
            try (var in = new ClassPathResource("templates/email/" + f).getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalArgumentException("Unknown email template: " + f, e);
            }
        });
    }
}
