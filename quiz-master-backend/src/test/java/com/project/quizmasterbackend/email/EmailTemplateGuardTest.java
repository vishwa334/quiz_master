package com.project.quizmasterbackend.email;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** What an admin may save in a template: known placeholders, no scripts, no unsafe links, within the size limits. */
class EmailTemplateGuardTest {

    static final Set<String> ALLOWED = Set.of("recipientName", "quizLink");


    @Test
    void aPlainTemplateWithKnownPlaceholdersPasses() {
        assertThat(EmailTemplateGuard.check("Hello {{recipientName}}", "<p>Hi {{recipientName}}</p><a href=\"{{quizLink}}\" style=\"color:#333\">Open</a>", "Hi {{recipientName}} {{quizLink}}", ALLOWED)).isEmpty();
    }

    @Test
    void unknownOrBrokenPlaceholdersAreRefusedInEveryField() {
        assertThat(EmailTemplateGuard.check("Hi {{nobody}}", "<p>x</p>", "x", ALLOWED)).containsKey("subject");
        assertThat(EmailTemplateGuard.check("Hi", "<p>{{nobody}}</p>", "x", ALLOWED)).containsKey("html");
        assertThat(EmailTemplateGuard.check("Hi", "<p>x</p>", "{{ recipientName", ALLOWED)).containsKey("text");
    }

    @Test
    void scriptsHandlersAndUnsafeLinksAreRefused() {
        assertThat(EmailTemplateGuard.check("Hi", "<script>alert(1)</script>", "x", ALLOWED)).containsKey("html");
        assertThat(EmailTemplateGuard.check("Hi", "<iframe src=\"https://a.example\"></iframe>", "x", ALLOWED)).containsKey("html");
        assertThat(EmailTemplateGuard.check("Hi", "<form action=\"https://a.example\"></form>", "x", ALLOWED)).containsKey("html");
        assertThat(EmailTemplateGuard.check("Hi", "<p onclick=\"x()\">a</p>", "x", ALLOWED)).containsKey("html");
        assertThat(EmailTemplateGuard.check("Hi", "<a href=\"javascript:alert(1)\">a</a>", "x", ALLOWED)).containsKey("html");
        assertThat(EmailTemplateGuard.check("Hi", "<img src=\"data:text/html;base64,AAAA\">", "x", ALLOWED)).containsKey("html");
        assertThat(EmailTemplateGuard.check("Hi", "<p style=\"background:url(javascript:x)\">a</p>", "x", ALLOWED)).containsKey("html");
        assertThat(EmailTemplateGuard.check("Hi <b>", "<p>x</p>", "x", ALLOWED)).containsKey("subject");
    }

    @Test
    void emptyAndOversizedFieldsAreRefused() {
        assertThat(EmailTemplateGuard.check(" ", "", null, ALLOWED)).containsKeys("subject", "html", "text");
        assertThat(EmailTemplateGuard.check("x".repeat(EmailTemplateGuard.MAX_SUBJECT + 1), "<p>x</p>", "x", ALLOWED)).containsKey("subject");
        assertThat(EmailTemplateGuard.check("Hi", "x".repeat(EmailTemplateGuard.MAX_HTML + 1), "x", ALLOWED)).containsKey("html");
    }
}
