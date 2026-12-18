package com.project.quizmasterbackend.email;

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

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z][A-Za-z0-9_]*)\\s*}}");
    private static final Pattern LAYOUT_TOKEN = Pattern.compile("\\{\\{\\{content}}}|\\{\\{title}}");
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]*");

    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public Rendered render(String template, Map<String, String> variables) {
        if (template == null || !NAME.matcher(template).matches()) {
            throw new IllegalArgumentException("Invalid email template name");
        }
        String txt = load(template + ".txt");
        String htmlBody = load(template + ".html");
        String layout = load("_layout.html");

        String subjectTemplate = "Quiz Master";
        String textTemplate = txt.replace("\r\n", "\n");
        if (textTemplate.startsWith("Subject:")) {
            int nl = textTemplate.indexOf('\n');
            subjectTemplate = (nl < 0 ? textTemplate : textTemplate.substring(0, nl)).substring("Subject:".length()).trim();
            textTemplate = nl < 0 ? "" : textTemplate.substring(nl + 1).stripLeading();
        }
        String subject = singleLine(substitute(subjectTemplate, variables, false));
        String text = substitute(textTemplate, variables, false).stripTrailing() + "\n";
        String html = wrap(layout, subject, substitute(htmlBody, variables, true));
        return new Rendered(subject, text, html);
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
