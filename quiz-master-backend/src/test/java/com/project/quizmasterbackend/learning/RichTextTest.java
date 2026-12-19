package com.project.quizmasterbackend.learning;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RichTextTest {

    static final String BASE = "https://quiz.example";
    static final String UUID = "123e4567-e89b-12d3-a456-426614174000";

    String clean(String html) {
        return RichText.clean(html, BASE);
    }

    @Test
    void keepsFormattingAndDropsEveryScriptVector() {
        String out = clean("<h2>Title</h2><p>Hello <strong>bold</strong> <em>it</em></p><script>alert(1)</script>"
                + "<p onclick=\"x()\" style=\"color:red\" class=\"c\">p</p><iframe src=\"https://evil.example\"></iframe>"
                + "<object data=\"x\"></object><embed src=\"x\"><form action=\"/x\"><input name=\"a\"></form>"
                + "<svg onload=\"alert(1)\"><script>1</script></svg><math><mi>x</mi></math><style>body{display:none}</style>"
                + "<link rel=\"stylesheet\" href=\"x.css\"><meta http-equiv=\"refresh\" content=\"0;url=x\"><base href=\"https://evil.example/\">");
        assertThat(out).contains("<h2>Title</h2>").contains("<strong>bold</strong>").contains("<em>it</em>");
        assertThat(out.toLowerCase()).doesNotContain("script").doesNotContain("onclick").doesNotContain("style").doesNotContain("iframe")
                .doesNotContain("object").doesNotContain("embed").doesNotContain("<form").doesNotContain("<input").doesNotContain("<svg")
                .doesNotContain("onload").doesNotContain("<link").doesNotContain("<meta").doesNotContain("<base").doesNotContain("class=");
    }

    @Test
    void linksAllowOnlySafeSchemesAndAlwaysGetRel() {
        for (String bad : new String[]{"javascript:alert(1)", "JaVaScRiPt:alert(1)", "  javascript:alert(1)", "java\tscript:alert(1)", "data:text/html;base64,PHNjcmlwdD4=",
                "vbscript:x", "&#106;avascript:alert(1)", "//evil.example/x", "\\\\evil.example"}) {
            String out = clean("<a href=\"" + bad + "\">x</a>");
            assertThat(out).as(bad).doesNotContainIgnoringCase("javascript").doesNotContain("data:").doesNotContain("vbscript").doesNotContain("evil.example");
        }
        String ok = clean("<a href=\"https://example.org/a\" target=\"_blank\" rel=\"opener\">a</a><a href=\"mailto:a@b.co\">m</a><a href=\"/learn/blog/x\">r</a>");
        assertThat(ok).contains("href=\"https://example.org/a\"").contains("href=\"mailto:a@b.co\"").contains("href=\"/learn/blog/x\"")
                .doesNotContain("target=").doesNotContain("opener\"").contains("rel=\"nofollow noopener noreferrer\"");
    }

    @Test
    void imagesAreKeptOnlyWhenTheyAreThisSitesOwnMedia() {
        String own = "/api/public/media/" + UUID + ".png";
        assertThat(clean("<img src=\"" + own + "\" alt=\"a\" onerror=\"x()\" width=\"300\" height=\"abc\">"))
                .contains("src=\"" + own + "\"").contains("alt=\"a\"").contains("width=\"300\"").doesNotContain("onerror").doesNotContain("height");
        assertThat(clean("<img src=\"" + BASE + own + "\">")).contains("src=\"" + own + "\"").doesNotContain("quiz.example");
        for (String bad : new String[]{"https://evil.example/x.png", "data:image/png;base64,AAAA", "javascript:alert(1)", "/api/public/media/../secret.png",
                "/api/org/questions", "/api/public/media/" + UUID + ".svg", "https://quiz.example.evil.example" + own, "x.png", "//evil.example/x.png"}) {
            assertThat(clean("<p>t</p><img src=\"" + bad + "\">")).as(bad).doesNotContain("<img");
        }
    }

    @Test
    void tablesAndListsSurviveAndBrokenHtmlIsRepaired() {
        String out = clean("<table><tbody><tr><td colspan=\"2\">c</td></tr></tbody></table><ul><li>a<li>b</ul><b><i>x</b></i><p>open");
        assertThat(out).contains("<table>").contains("colspan=\"2\"").contains("<li>a</li>").contains("<li>b</li>");
        assertThat(clean(clean(out))).isEqualTo(clean(out)); // cleaning twice changes nothing
        assertThat(clean(null)).isEmpty();
        assertThat(clean("   ")).isEmpty();
        assertThat(clean("plain text &lt;script&gt;")).doesNotContain("<script");
    }

    @Test
    void textReadingTimeAndExcerptComeFromTheVisibleText() {
        String html = "<h1>Heading</h1><p>" + "word ".repeat(450) + "</p><script>hidden()</script>";
        assertThat(RichText.text(html)).startsWith("Heading word").doesNotContain("hidden").doesNotContain("<");
        assertThat(RichText.readingMinutes(html)).isEqualTo(3);
        assertThat(RichText.readingMinutes("<p>short</p>")).isEqualTo(1);
        assertThat(RichText.readingMinutes("")).isNull();
        assertThat(RichText.excerpt(html, 20).length()).isLessThanOrEqualTo(21);
        assertThat(RichText.excerpt("<p>short</p>", 50)).isEqualTo("short");
    }
}
