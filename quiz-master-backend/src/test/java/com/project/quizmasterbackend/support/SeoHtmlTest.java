package com.project.quizmasterbackend.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SeoHtmlTest {

    static final String HOSTILE = "<script>alert(1)</script> \"Quiz\" & 'more'";

    static SeoHtml.Meta meta(String title, String description, String json) {
        return new SeoHtml.Meta("Quiz Master", title, description, "https://quiz.example/quiz/a", "https://quiz.example/logo.png", "website", false, json);
    }

    @Test
    void everyValueIsEscapedInTextAndAttributes() {
        String tags = SeoHtml.headTags(meta(HOSTILE, HOSTILE, null));
        assertThat(tags).doesNotContain("<script>alert(1)").doesNotContain("</script>");
        assertThat(tags).contains("<title>&lt;script&gt;alert(1)&lt;/script&gt; &quot;Quiz&quot; &amp; &#39;more&#39;</title>");
        assertThat(tags).contains("<meta property=\"og:title\" content=\"&lt;script&gt;alert(1)&lt;/script&gt; &quot;Quiz&quot; &amp; &#39;more&#39;\" />");
        assertThat(tags).contains("og:description").contains("og:url").contains("og:image").contains("twitter:card\" content=\"summary_large_image\"")
                .contains("<link rel=\"canonical\" href=\"https://quiz.example/quiz/a\" />");
    }

    @Test
    void jsonLdCannotCloseTheScriptTag() {
        String json = SeoHtml.jsonLd(new ObjectMapper(), Map.of("name", "</script><script>alert(1)</script> & x"));
        assertThat(json).doesNotContain("<").doesNotContain(">").doesNotContain("&");
        String tags = SeoHtml.headTags(meta("t", "d", json));
        assertThat(tags.split("</script>", -1)).hasSize(2); // exactly one closing tag: ours
        assertThat(tags).contains("application/ld+json").contains("\\u003c/script\\u003e");
    }

    @Test
    void injectReplacesTheAppsOwnTitleDescriptionAndCanonical() {
        String index = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"/>\n<meta name=\"description\" content=\"old\" />\n"
                + "<link rel=\"canonical\" href=\"https://old\"/>\n<title>Quiz Master</title>\n</head><body><div id=\"root\"></div></body></html>";
        String html = SeoHtml.inject(index, meta(HOSTILE, "About", null));
        assertThat(html).doesNotContain("content=\"old\"").doesNotContain("https://old").doesNotContain("<title>Quiz Master</title>");
        assertThat(html).contains("<div id=\"root\"></div>").contains("<meta charset=\"utf-8\"/>");
        assertThat(html.indexOf("<title>")).isLessThan(html.indexOf("</head>"));
        assertThat(html.split("<title>", -1)).hasSize(2);
        assertThat(html).doesNotContain("<script>alert(1)");
    }

    @Test
    void noindexPagesSayso() {
        SeoHtml.Meta m = new SeoHtml.Meta("Quiz Master", "Quiz Master", null, null, null, "website", true, null);
        assertThat(SeoHtml.headTags(m)).contains("<meta name=\"robots\" content=\"noindex\" />").contains("twitter:card\" content=\"summary\"")
                .doesNotContain("og:image");
    }

    @Test
    void minimalPageHasTheTagsAndAScriptThatCannotLoop() {
        String html = SeoHtml.minimal(meta(HOSTILE, "d", null), "https://quiz.example", "/quiz/a", new ObjectMapper());
        assertThat(html).startsWith("<!DOCTYPE html>").contains("og:title").contains("location.origin !== \"https://quiz.example\"")
                .contains("location.replace(\"https://quiz.example/quiz/a\")").doesNotContain("<script>alert(1)");
    }

    @Test
    void shortenKeepsOneLineOfAtMost160Characters() {
        assertThat(SeoHtml.shorten("  a\n\n b  ")).isEqualTo("a b");
        assertThat(SeoHtml.shorten("x".repeat(500))).hasSize(SeoHtml.DESCRIPTION_CHARS).endsWith("\u2026");
        assertThat(SeoHtml.shorten("   ")).isNull();
        assertThat(SeoHtml.shorten(null)).isNull();
    }
}
