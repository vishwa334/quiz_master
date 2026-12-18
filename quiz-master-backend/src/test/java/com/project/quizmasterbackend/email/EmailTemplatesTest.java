package com.project.quizmasterbackend.email;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailTemplatesTest {

    private final EmailTemplates templates = new EmailTemplates();

    private Map<String, String> invite(String name, String college) {
        return Map.of("recipientName", name, "collegeName", college, "roleLabel", "a student",
                "loginLink", "https://quiz.example/login", "username", "pat.one");
    }

    @Test
    void htmlEscapesEveryVariable() {
        var r = templates.render("member-invite", invite("<script>alert(1)</script>", "Tom & \"Jerry\" <b>College</b>"));
        assertThat(r.html()).doesNotContain("<script>").doesNotContain("<b>College</b>");
        assertThat(r.html()).contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .contains("Tom &amp; &quot;Jerry&quot; &lt;b&gt;College&lt;/b&gt;");
        // the title in the layout is escaped as well
        assertThat(r.html()).contains("<title>You have been added to Tom &amp; &quot;Jerry&quot; &lt;b&gt;College&lt;/b&gt; on Quiz Master</title>");
    }

    @Test
    void layoutBrandingAndPlainTextAlternative() {
        var r = templates.render("member-invite", invite("Pat", "Alpha College"));
        assertThat(r.html()).contains("#4338ca").contains("Quiz Master").contains("https://quiz.example/login");
        assertThat(r.text()).contains("Hello Pat").contains("pat.one").contains("https://quiz.example/login").doesNotContain("<");
        assertThat(r.subject()).isEqualTo("You have been added to Alpha College on Quiz Master");
        assertThat(r.text()).doesNotContain("Subject:");
        assertThat(r.text().toLowerCase()).doesNotContain("password:");
    }

    @Test
    void subjectHasNoLineBreaks() {
        var r = templates.render("member-invite", invite("Pat", "Alpha\r\nBcc: evil@example.com"));
        assertThat(r.subject()).doesNotContain("\n").doesNotContain("\r");
    }

    @Test
    void valuesAreNotExpandedTwice() {
        var r = templates.render("member-invite", invite("{{username}}", "Alpha"));
        assertThat(r.html()).contains("Hello {{username}},");
        assertThat(r.text()).contains("Hello {{username}},");
    }

    @Test
    void missingVariableUnknownTemplateAndBadNamesFail() {
        assertThatThrownBy(() -> templates.render("member-invite", Map.of("recipientName", "x")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("missing");
        assertThatThrownBy(() -> templates.render("nope", Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> templates.render("../application", Map.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> templates.render(null, Map.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void allThreeInitialTemplatesRender() {
        assertThat(templates.render("test-email", Map.of("requestedBy", "an admin", "sentOn", "2026-12-18", "provider", "DEV")).html())
                .contains("2026-12-18");
        var done = templates.render("import-finished", Map.of("recipientName", "Cora", "collegeName", "Alpha", "createdCount", "10",
                "addedCount", "2", "skippedCount", "1", "reviewLink", "https://quiz.example/imports/1"));
        assertThat(done.text()).contains("New accounts created: 10");
        assertThat(done.html()).contains("https://quiz.example/imports/1");
    }

    @Test
    void creatorWelcomeContainsTheLinkAndEscapesTheName() {
        var r = templates.render("creator-welcome", Map.of("recipientName", "<b>Priya</b>",
                "publicLink", "https://quiz.example/creator/priya-maths"));
        assertThat(r.subject()).isEqualTo("Your Quiz Master creator profile is live");
        assertThat(r.text()).contains("Hello <b>Priya</b>,").contains("https://quiz.example/creator/priya-maths").doesNotContain("Subject:");
        assertThat(r.html()).contains("href=\"https://quiz.example/creator/priya-maths\"").contains("&lt;b&gt;Priya&lt;/b&gt;")
                .doesNotContain("<b>Priya</b>");
        assertThatThrownBy(() -> templates.render("creator-welcome", Map.of("recipientName", "x")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
