package com.project.quizmasterbackend.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SiteContentSchemaTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> KNOWN_IMAGES = Set.of("11111111-1111-1111-1111-111111111111.png");

    private Map<String, String> check(String page, String section, String content) throws Exception {
        JsonNode node = JSON.readTree(content);
        return SiteContentSchema.validate(page, section, node, KNOWN_IMAGES::contains);
    }

    private Map<String, String> hero(String fields) throws Exception {
        return check("home", "hero", "{\"visible\":true" + (fields.isEmpty() ? "" : "," + fields) + "}");
    }

    @Test
    void validContentPasses() throws Exception {
        assertThat(hero("\"headline\":\"Run exams\",\"subheadline\":\"Line one\\nLine two\","
                + "\"image\":\"11111111-1111-1111-1111-111111111111.png\","
                + "\"ctas\":[{\"label\":\"Go\",\"link\":\"/pricing\"},{\"label\":\"Docs\",\"link\":\"https://example.com/a?b=1\"}]"))
                .isEmpty();
    }

    @Test
    void emptyImageAndLinkAreAllowed() throws Exception {
        assertThat(hero("\"image\":\"\",\"ctas\":[{\"label\":\"x\",\"link\":\"\"}]")).isEmpty();
    }

    @Test
    void unknownKeyIsRejected() throws Exception {
        assertThat(hero("\"nope\":\"x\"")).containsKey("nope");
        assertThat(hero("\"ctas\":[{\"label\":\"x\",\"extra\":\"y\"}]")).containsKey("ctas[0].extra");
    }

    @Test
    void wrongTypeIsRejected() throws Exception {
        assertThat(hero("\"headline\":42")).containsKey("headline");
        assertThat(hero("\"ctas\":\"not a list\"")).containsKey("ctas");
        assertThat(hero("\"ctas\":[\"text\"]")).containsKey("ctas[0]");
        assertThat(check("home", "features", "{\"visible\":true,\"items\":[{\"title\":\"a\",\"comingSoon\":\"yes\"}]}"))
                .containsKey("items[0].comingSoon");
        assertThat(check("home", "hero", "{\"visible\":\"true\"}")).containsKey("visible");
    }

    @Test
    void visibleIsRequired() throws Exception {
        assertThat(check("home", "hero", "{\"headline\":\"x\"}")).containsKey("visible");
    }

    @Test
    void tooLongIsRejected() throws Exception {
        assertThat(hero("\"headline\":\"" + "a".repeat(121) + "\"")).containsKey("headline");
        assertThat(hero("\"headline\":\"" + "a".repeat(120) + "\"")).isEmpty();
        StringBuilder many = new StringBuilder("\"ctas\":[");
        for (int i = 0; i < 5; i++) many.append(i == 0 ? "" : ",").append("{\"label\":\"x\"}");
        assertThat(hero(many.append("]").toString())).containsKey("ctas");
    }

    @Test
    void badLinksAreRejected() throws Exception {
        for (String bad : new String[]{"javascript:alert(1)", "http://example.com", "//evil.com", "/\\\\evil.com",
                "pricing", "https://", "/a b", "data:text/html,x", "mailto:a@b.c"}) {
            assertThat(hero("\"ctas\":[{\"link\":\"" + bad + "\"}]")).as(bad).containsKey("ctas[0].link");
        }
        assertThat(hero("\"ctas\":[{\"link\":\"/a/b?c=d#e\"}]")).isEmpty();
    }

    @Test
    void htmlIsRejectedButLessThanSignsAreFine() throws Exception {
        assertThat(hero("\"headline\":\"<b>Bold</b>\"")).containsKey("headline");
        assertThat(hero("\"headline\":\"</script>\"")).containsKey("headline");
        assertThat(hero("\"subheadline\":\"hello <img src=x onerror=1>\"")).containsKey("subheadline");
        assertThat(hero("\"headline\":\"5 < 6 and 7 > 3\"")).isEmpty();
    }

    @Test
    void unknownImageKeyIsRejected() throws Exception {
        assertThat(hero("\"image\":\"22222222-2222-2222-2222-222222222222.png\"")).containsKey("image");
        assertThat(hero("\"image\":\"../../etc/passwd\"")).containsKey("image");
    }

    @Test
    void nonObjectContentAndUnknownSectionAreRejected() throws Exception {
        assertThat(check("home", "hero", "[1,2]")).containsKey("content");
        assertThat(check("home", "nosuch", "{\"visible\":true}")).containsKey("section");
        assertThat(check("nopage", "main", "{\"visible\":true}")).containsKey("section");
    }

    @Test
    void registryListsEveryPageAndSection() {
        assertThat(SiteContentSchema.pages()).containsExactly("home", "about", "pricing", "contact", "terms", "privacy",
                "refund", "become_creator", "college_registration");
        assertThat(SiteContentSchema.sections("home")).containsExactly("hero", "audiences", "subjects", "how_it_works", "features", "faq", "cta", "footer");
        assertThat(SiteContentSchema.sections("college_registration")).containsExactly("intro");
        assertThat(SiteContentSchema.hasSection("about", "main")).isTrue();
        assertThat(SiteContentSchema.hasPage("x")).isFalse();
    }

    @Test
    void subjectsAndFaqSectionsAreAccepted() throws Exception {
        assertThat(check("home", "subjects", "{\"visible\":true,\"heading\":\"H\",\"intro\":\"I\",\"items\":[{\"title\":\"Maths\",\"description\":\"d\",\"image\":\"\"}]}")).isEmpty();
        assertThat(check("home", "subjects", "{\"visible\":true,\"items\":[{\"title\":\"M\",\"image\":\"11111111-1111-1111-1111-111111111111.png\"}]}")).isEmpty();
        assertThat(check("home", "subjects", "{\"visible\":true,\"items\":[{\"title\":\"M\",\"image\":\"nope.png\"}]}")).containsKey("items[0].image");
        assertThat(check("home", "faq", "{\"visible\":true,\"heading\":\"FAQ\",\"items\":[{\"question\":\"Q?\",\"answer\":\"A\"}]}")).isEmpty();
        assertThat(check("home", "faq", "{\"visible\":true,\"items\":[{\"question\":\"Q\",\"answer\":\"<b>x</b>\"}]}")).containsKey("items[0].answer");
        assertThat(check("home", "faq", "{\"visible\":true,\"items\":[{\"question\":\"Q\",\"extra\":\"x\"}]}")).containsKey("items[0].extra");
    }
}
