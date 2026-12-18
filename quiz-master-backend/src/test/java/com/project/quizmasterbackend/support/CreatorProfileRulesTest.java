package com.project.quizmasterbackend.support;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CreatorProfileRulesTest {

    Map<String, String> errors = CreatorProfileRules.newErrors();

    @Test
    void websiteMustBeHttpsWithARealHost() {
        assertThat(CreatorProfileRules.websiteUrl("https://example.com/me?x=1", errors)).isEqualTo("https://example.com/me?x=1");
        assertThat(CreatorProfileRules.websiteUrl("  https://sub.example.co.in  ", errors)).isEqualTo("https://sub.example.co.in");
        assertThat(CreatorProfileRules.websiteUrl("", errors)).isNull();
        assertThat(CreatorProfileRules.websiteUrl(null, errors)).isNull();
        assertThat(errors).isEmpty();
        for (String bad : new String[]{"http://example.com", "example.com", "javascript:alert(1)", "data:text/html,x", "ftp://example.com",
                "https://", "https://localhost", "https://user:pw@example.com", "https://exa mple.com", "https://example.com/a b",
                "//example.com", "https://.example.com", "https://example."}) {
            Map<String, String> e = CreatorProfileRules.newErrors();
            assertThat(CreatorProfileRules.websiteUrl(bad, e)).as(bad).isNull();
            assertThat(e).as(bad).containsKey("links.website");
        }
    }

    @Test
    void urlOver255CharactersIsRejected() {
        String url = "https://example.com/" + "a".repeat(240);
        assertThat(url.length()).isGreaterThan(255);
        assertThat(CreatorProfileRules.websiteUrl(url, errors)).isNull();
        assertThat(errors).containsKey("links.website");
    }

    @Test
    void youtubeHostMustMatch() {
        for (String ok : new String[]{"https://youtube.com/@priya", "https://www.youtube.com/channel/UC123", "https://m.youtube.com/@a", "https://youtu.be/abc", "HTTPS://YouTube.com/x"}) {
            Map<String, String> e = CreatorProfileRules.newErrors();
            assertThat(CreatorProfileRules.youtubeUrl(ok, e)).as(ok).isEqualTo(ok);
            assertThat(e).as(ok).isEmpty();
        }
        for (String bad : new String[]{"https://notyoutube.com/x", "https://youtube.com.evil.com/x", "https://example.com/youtube.com",
                "http://youtube.com/x", "https://vimeo.com/x", "https://evilyoutu.be/x"}) {
            Map<String, String> e = CreatorProfileRules.newErrors();
            assertThat(CreatorProfileRules.youtubeUrl(bad, e)).as(bad).isNull();
            assertThat(e).as(bad).containsKey("links.youtube");
        }
    }

    @Test
    void linkedinHostMustMatch() {
        for (String ok : new String[]{"https://linkedin.com/in/priya", "https://www.linkedin.com/in/priya", "https://in.linkedin.com/in/p"}) {
            Map<String, String> e = CreatorProfileRules.newErrors();
            assertThat(CreatorProfileRules.linkedinUrl(ok, e)).as(ok).isEqualTo(ok);
            assertThat(e).isEmpty();
        }
        for (String bad : new String[]{"https://notlinkedin.com/in/x", "https://linkedin.com.evil.com/in/x", "http://linkedin.com/in/x", "https://twitter.com/x"}) {
            Map<String, String> e = CreatorProfileRules.newErrors();
            assertThat(CreatorProfileRules.linkedinUrl(bad, e)).as(bad).isNull();
            assertThat(e).as(bad).containsKey("links.linkedin");
        }
    }

    @Test
    void subjectsAreCleanedDeduplicatedAndLimited() {
        assertThat(CreatorProfileRules.subjects(List.of(" Maths ", "maths", "Physics", " ", "Organic  Chemistry"), errors))
                .containsExactly("Maths", "Physics", "Organic Chemistry");
        assertThat(CreatorProfileRules.subjects(null, errors)).isEmpty();
        assertThat(errors).isEmpty();

        List<String> ten = new ArrayList<>();
        for (int i = 0; i < 10; i++) ten.add("Subject " + i);
        assertThat(CreatorProfileRules.subjects(ten, errors)).hasSize(10);
        assertThat(errors).isEmpty();

        ten.add("One more");
        CreatorProfileRules.subjects(ten, errors);
        assertThat(errors).containsKey("subjects");
    }

    @Test
    void subjectOver40CharactersIsRejected() {
        CreatorProfileRules.subjects(List.of("a".repeat(41)), errors);
        assertThat(errors).containsKey("subjects");
        Map<String, String> ok = CreatorProfileRules.newErrors();
        assertThat(CreatorProfileRules.subjects(List.of("a".repeat(40)), ok)).hasSize(1);
        assertThat(ok).isEmpty();
    }

    @Test
    void displayNameRequiredAndLimited() {
        assertThat(CreatorProfileRules.displayName("  Priya \n Sharma ", errors)).isEqualTo("Priya Sharma");
        assertThat(errors).isEmpty();
        assertThat(CreatorProfileRules.displayName("   ", errors)).isNull();
        assertThat(errors).containsKey("displayName");
        Map<String, String> e2 = CreatorProfileRules.newErrors();
        assertThat(CreatorProfileRules.displayName("x".repeat(101), e2)).isNull();
        assertThat(e2).containsKey("displayName");
        assertThat(CreatorProfileRules.displayName("x".repeat(100), CreatorProfileRules.newErrors())).hasSize(100);
    }

    @Test
    void optionalTextIsTrimmedBlankBecomesNullAndLengthIsChecked() {
        assertThat(CreatorProfileRules.text("  hello  ", 10, "bio", errors)).isEqualTo("hello");
        assertThat(CreatorProfileRules.text("   ", 10, "bio", errors)).isNull();
        assertThat(CreatorProfileRules.text(null, 10, "bio", errors)).isNull();
        assertThat(errors).isEmpty();
        assertThat(CreatorProfileRules.text("x".repeat(11), 10, "bio", errors)).isNull();
        assertThat(errors).containsKey("bio");
    }
}
