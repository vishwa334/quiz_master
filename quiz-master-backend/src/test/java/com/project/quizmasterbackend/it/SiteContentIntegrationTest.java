package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.SiteContentSchema;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Admin-editable site content and media library on the real PostgreSQL schema "it_test", with real JWTs. */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username="
})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SiteContentIntegrationTest {

    static final String PW = "Passw0rd!2026";
    static Path mediaDir;

    @DynamicPropertySource
    static void mediaProps(DynamicPropertyRegistry registry) throws IOException {
        mediaDir = Files.createTempDirectory("qm-media-test");
        registry.add("app.media.dir", () -> mediaDir.toString());
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired org.springframework.transaction.PlatformTransactionManager txManager;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    String adminToken;
    String userToken;

    @BeforeAll
    void createAccounts() throws Exception {
        adminToken = token(newUser("sadmin", "ADMIN"));
        userToken = token(newUser("suser", "USER"));
    }

    String newUser(String prefix, String role) {
        String name = prefix + run;
        User u = new User();
        u.setUsername(name);
        u.setEmail(name + "@example.test");
        u.setFirstName("Site");
        u.setPassword(encoder.encode(PW));
        u.setActive(true);
        Set<Role> r = new HashSet<>();
        r.add(roles.findById(role).orElseThrow());
        u.setRoles(r);
        users.save(u);
        return name;
    }

    String token(String username) throws Exception {
        return send(HttpMethod.POST, null, "/api/login", Map.of("username", username, "password", PW), 200).get("jwtToken").asText();
    }

    // ------------------------------------------------------------------ helpers

    MockHttpServletResponse raw(HttpMethod method, String token, String url, Object body) throws Exception {
        MockHttpServletRequestBuilder b = request(method, url);
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json.writeValueAsString(body));
        return mvc.perform(b).andReturn().getResponse();
    }

    JsonNode send(HttpMethod method, String token, String url, Object body, int expected) throws Exception {
        MockHttpServletResponse res = raw(method, token, url, body);
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as("%s %s -> %s", method, url, text).isEqualTo(expected);
        return text.isBlank() ? json.createObjectNode() : json.readTree(text);
    }

    JsonNode get(String tok, String url, int status) throws Exception { return send(HttpMethod.GET, tok, url, null, status); }

    MockHttpServletResponse upload(String tok, String filename, String contentType, byte[] bytes) throws Exception {
        MockHttpServletRequestBuilder b = multipart("/api/admin/media").file(new MockMultipartFile("file", filename, contentType, bytes));
        if (tok != null) b.header("Authorization", "Bearer " + tok);
        return mvc.perform(b).andReturn().getResponse();
    }

    static byte[] png() throws IOException {
        BufferedImage img = new BufferedImage(8, 5, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    int auditCount(String action) throws Exception {
        // counted in the database: the API page is capped at 100 rows, which repeated runs on one database exceed
        return jdbc.queryForObject("select count(*) from audit_log where action = ?", Integer.class, action);
    }

    // ------------------------------------------------------------------ public

    @Test
    void publicEndpointReturnsSeededPublishedContentForEveryPage() throws Exception {
        for (String page : SiteContentSchema.pages()) {
            MockHttpServletResponse res = raw(HttpMethod.GET, null, "/api/public/site-content/" + page, null);
            assertThat(res.getStatus()).as(page).isEqualTo(200);
            assertThat(res.getHeader("Cache-Control")).contains("max-age=60");
            JsonNode body = json.readTree(res.getContentAsString(StandardCharsets.UTF_8));
            assertThat(body.get("page").asText()).isEqualTo(page);
            for (String section : SiteContentSchema.sections(page)) {
                JsonNode content = body.path("sections").path(section);
                assertThat(content.isObject()).as(page + "/" + section).isTrue();
                assertThat(content.get("visible").asBoolean()).isTrue();
                // seeded content must satisfy its own schema (images are empty in the seed)
                assertThat(SiteContentSchema.validate(page, section, content, k -> false)).as(page + "/" + section).isEmpty();
            }
        }
        JsonNode terms = get(null, "/api/public/site-content/terms", 200);
        assertThat(terms.at("/sections/main/notice").asText()).contains("Draft").contains("lawyer");
        assertThat(get(null, "/api/public/site-content/pricing", 200).toString()).contains("Free during early access");
    }

    @Test
    void unknownPageIsNotFound() throws Exception {
        get(null, "/api/public/site-content/nosuchpage", 404);
        get(adminToken, "/api/admin/site-content/nosuchpage", 404);
        send(HttpMethod.PUT, adminToken, "/api/admin/site-content/home/nosuch", Map.of("visible", true), 404);
    }

    // ------------------------------------------------------------------ draft / publish / history / restore

    @Test
    void draftPublishHistoryRestoreFlow() throws Exception {
        String url = "/api/admin/site-content/about/main";
        int savedBefore = auditCount("SITE_CONTENT_SAVED");
        int publishedBefore = auditCount("SITE_CONTENT_PUBLISHED");
        int restoredBefore = auditCount("SITE_CONTENT_RESTORED");

        JsonNode start = findSection(get(adminToken, "/api/admin/site-content/about", 200), "main");
        int n = start.get("publishedVersion").asInt();
        assertThat(n).isGreaterThanOrEqualTo(1);
        // What "restore version 1" must bring back is whatever the history holds for version 1 (the seed content). It is
        // read from the history, not hard-coded or taken from the published copy: on a freshly migrated schema the
        // published copy is a later seed version (V6), on a reused schema it may be a restored copy.
        JsonNode versionOne = historyVersion(url, 1);
        assertThat(versionOne).as("history keeps version 1").isNotNull();
        String marker = "Edited title " + run;

        // 1. save draft: public unchanged
        Map<String, Object> edited = Map.of("visible", true, "title", marker, "intro", "New intro");
        JsonNode saved = send(HttpMethod.PUT, adminToken, url, edited, 200);
        assertThat(saved.at("/draft/title").asText()).isEqualTo(marker);
        assertThat(saved.get("hasUnpublishedChanges").asBoolean()).isTrue();
        assertThat(saved.get("publishedVersion").asInt()).isEqualTo(n);
        assertThat(get(null, "/api/public/site-content/about", 200).toString()).doesNotContain(marker);

        // 2. publish: public changes, version n+1, history has it
        JsonNode published = send(HttpMethod.POST, adminToken, url + "/publish", null, 200);
        assertThat(published.get("publishedVersion").asInt()).isEqualTo(n + 1);
        assertThat(published.get("hasUnpublishedChanges").asBoolean()).isFalse();
        assertThat(get(null, "/api/public/site-content/about", 200).at("/sections/main/title").asText()).isEqualTo(marker);
        JsonNode hist = get(adminToken, url + "/history", 200);
        assertThat(hist.at("/items/0/version").asInt()).isEqualTo(n + 1);
        assertThat(hist.at("/items/0/content/title").asText()).isEqualTo(marker);
        assertThat(hist.get("items").size()).isGreaterThanOrEqualTo(2);

        // 3. restore v1 into the draft only
        JsonNode restored = send(HttpMethod.POST, adminToken, url + "/restore/1", null, 200);
        assertThat(restored.get("draft")).isEqualTo(versionOne);
        assertThat(restored.get("publishedVersion").asInt()).isEqualTo(n + 1);
        assertThat(get(null, "/api/public/site-content/about", 200).at("/sections/main/title").asText()).isEqualTo(marker);
        send(HttpMethod.POST, adminToken, url + "/restore/9999", null, 404);

        // 4. publish again: version n+2, public back to the original content
        JsonNode again = send(HttpMethod.POST, adminToken, url + "/publish", null, 200);
        assertThat(again.get("publishedVersion").asInt()).isEqualTo(n + 2);
        assertThat(get(null, "/api/public/site-content/about", 200).at("/sections/main")).isEqualTo(versionOne);

        // history is cursor-paged and complete
        JsonNode page1 = get(adminToken, url + "/history?limit=1", 200);
        assertThat(page1.get("items").size()).isEqualTo(1);
        assertThat(page1.get("nextCursor").isNull()).isFalse();
        JsonNode page2 = get(adminToken, url + "/history?limit=1&cursor=" + page1.get("nextCursor").asLong(), 200);
        assertThat(page2.at("/items/0/version").asInt()).isEqualTo(n + 1);

        // audit rows
        assertThat(auditCount("SITE_CONTENT_SAVED")).isEqualTo(savedBefore + 1);
        assertThat(auditCount("SITE_CONTENT_PUBLISHED")).isEqualTo(publishedBefore + 2);
        assertThat(auditCount("SITE_CONTENT_RESTORED")).isEqualTo(restoredBefore + 1);
    }

    /** Content of one published version from the cursor-paged history, or null when it is not there. */
    private JsonNode historyVersion(String url, int version) throws Exception {
        Long cursor = null;
        do {
            JsonNode page = get(adminToken, url + "/history?limit=100" + (cursor == null ? "" : "&cursor=" + cursor), 200);
            for (JsonNode item : page.get("items")) if (item.get("version").asInt() == version) return item.get("content");
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asLong();
        } while (cursor != null);
        return null;
    }

    @Test
    void adminPageShowsDraftAndPublishedForEverySection() throws Exception {
        JsonNode page = get(adminToken, "/api/admin/site-content/home", 200);
        assertThat(page.get("sections").size()).isEqualTo(8);
        assertThat(page.at("/sections/0/section").asText()).isEqualTo("hero");
        assertThat(page.at("/sections/0/draft").isObject()).isTrue();
        assertThat(page.at("/sections/0/published").isObject()).isTrue();
    }

    @Test
    void invalidContentIsRejectedWithFieldPaths() throws Exception {
        String url = "/api/admin/site-content/home/hero";
        JsonNode before = findSection(get(adminToken, "/api/admin/site-content/home", 200), "hero");

        JsonNode e = send(HttpMethod.PUT, adminToken, url, json.readTree(
                "{\"visible\":true,\"headline\":\"<script>x</script>\",\"bogus\":1,\"subheadline\":\"" + "a".repeat(401)
                        + "\",\"ctas\":[{\"label\":\"x\",\"link\":\"javascript:alert(1)\"}],"
                        + "\"image\":\"33333333-3333-3333-3333-333333333333.png\"}"), 400);
        assertThat(e.at("/error/code").asText()).isEqualTo("VALIDATION_FAILED");
        JsonNode fields = e.at("/error/fields");
        for (String f : new String[]{"headline", "bogus", "subheadline", "ctas[0].link", "image"}) {
            assertThat(fields.has(f)).as(f).isTrue();
        }
        send(HttpMethod.PUT, adminToken, url, "[1,2,3]", 400);
        send(HttpMethod.PUT, adminToken, url, "{\"headline\":\"no visible\"}", 400);
        send(HttpMethod.PUT, adminToken, url, "not json", 400);

        // the draft is untouched by rejected saves
        JsonNode after = findSection(get(adminToken, "/api/admin/site-content/home", 200), "hero");
        assertThat(after.get("draft")).isEqualTo(before.get("draft"));
    }

    // ------------------------------------------------------------------ media

    @Test
    void uploadedPngIsServedWithSafeHeadersAndCanBeUsedInContent() throws Exception {
        int before = auditCount("MEDIA_UPLOADED");
        byte[] bytes = png();
        // client content type and file name are lies; the bytes decide
        MockHttpServletResponse res = upload(adminToken, "../../evil.svg", "image/svg+xml", bytes);
        assertThat(res.getStatus()).as(res.getContentAsString(StandardCharsets.UTF_8)).isEqualTo(200);
        JsonNode m = json.readTree(res.getContentAsString(StandardCharsets.UTF_8));
        String key = m.get("storageKey").asText();
        assertThat(key).matches("[0-9a-f-]{36}\\.png");
        assertThat(m.get("contentType").asText()).isEqualTo("image/png");
        assertThat(m.get("width").asInt()).isEqualTo(8);
        assertThat(m.get("height").asInt()).isEqualTo(5);
        assertThat(m.get("sizeBytes").asLong()).isEqualTo(bytes.length);
        assertThat(m.get("url").asText()).isEqualTo("/api/public/media/" + key);
        assertThat(Files.exists(mediaDir.resolve(key))).isTrue();

        // public, no login
        MockHttpServletResponse served = mvc.perform(request(HttpMethod.GET, "/api/public/media/" + key)).andReturn().getResponse();
        assertThat(served.getStatus()).isEqualTo(200);
        assertThat(served.getContentType()).isEqualTo("image/png");
        assertThat(served.getContentAsByteArray()).isEqualTo(bytes);
        assertThat(served.getHeaders("X-Content-Type-Options")).containsExactly("nosniff");
        assertThat(served.getHeader("Cache-Control")).contains("max-age=31536000").contains("public").contains("immutable");
        get(null, "/api/public/media/11111111-1111-1111-1111-111111111111.png", 404);
        get(null, "/api/public/media/notakey", 404);

        // listed (cursor paged, newest first) and usable as an image reference
        JsonNode list = get(adminToken, "/api/admin/media?limit=5", 200);
        assertThat(list.at("/items/0/storageKey").asText()).isEqualTo(key);
        JsonNode content = json.readTree("{\"visible\":true,\"headline\":\"With image\",\"image\":\"" + key + "\"}");
        send(HttpMethod.PUT, adminToken, "/api/admin/site-content/home/hero", content, 200);
        // put the hero draft back to what is published, so later runs start clean
        JsonNode hero = findSection(get(adminToken, "/api/admin/site-content/home", 200), "hero");
        send(HttpMethod.PUT, adminToken, "/api/admin/site-content/home/hero", hero.get("published"), 200);

        assertThat(auditCount("MEDIA_UPLOADED")).isEqualTo(before + 1);
    }

    @Test
    void mediaListIsCursorPaged() throws Exception {
        for (int i = 0; i < 2; i++) assertThat(upload(adminToken, "p" + i + ".png", "image/png", png()).getStatus()).isEqualTo(200);
        JsonNode p1 = get(adminToken, "/api/admin/media?limit=1", 200);
        assertThat(p1.get("items").size()).isEqualTo(1);
        long next = p1.get("nextCursor").asLong();
        JsonNode p2 = get(adminToken, "/api/admin/media?limit=1&cursor=" + next, 200);
        assertThat(p2.at("/items/0/id").asLong()).isLessThan(p1.at("/items/0/id").asLong());
        get(adminToken, "/api/admin/media?limit=0", 400);
    }

    @Test
    void notAnAllowedImageIsRejected() throws Exception {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>";
        byte[][] bad = {
                svg.getBytes(StandardCharsets.UTF_8),
                "hello, this is not an image".getBytes(StandardCharsets.UTF_8),
                "GIF89a\u0001\u0000\u0001\u0000\u0000\u0000".getBytes(StandardCharsets.ISO_8859_1),
                new byte[]{'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0, 4, 0, 0, 0, (byte) 0xFF, (byte) 0xFF, 0, 0},
                new byte[0],
        };
        String[][] names = {{"logo.svg", "image/svg+xml"}, {"photo.png", "image/png"}, {"anim.png", "image/png"},
                {"setup.png", "image/png"}, {"empty.png", "image/png"}};
        for (int i = 0; i < bad.length; i++) {
            MockHttpServletResponse res = upload(adminToken, names[i][0], names[i][1], bad[i]);
            assertThat(res.getStatus()).as(names[i][0] + " " + res.getContentAsString(StandardCharsets.UTF_8)).isEqualTo(400);
            assertThat(json.readTree(res.getContentAsString(StandardCharsets.UTF_8)).at("/error/fields/file").isTextual()).isTrue();
        }
        // a PNG signature followed by garbage is not a readable image
        byte[] fake = new byte[200];
        System.arraycopy(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}, 0, fake, 0, 8);
        assertThat(upload(adminToken, "fake.png", "image/png", fake).getStatus()).isEqualTo(400);
    }

    @Test
    void imageOverTwoMegabytesIsRejected() throws Exception {
        byte[] big = new byte[2 * 1024 * 1024 + 1];
        byte[] p = png();
        System.arraycopy(p, 0, big, 0, p.length);
        MockHttpServletResponse res = upload(adminToken, "big.png", "image/png", big);
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(json.readTree(res.getContentAsString(StandardCharsets.UTF_8)).at("/error/fields/file").asText()).contains("2 MB");
    }

    // ------------------------------------------------------------------ access control

    @Test
    void adminApisRejectNonAdminAndAnonymous() throws Exception {
        String[][] calls = {
                {"GET", "/api/admin/site-content/home"},
                {"PUT", "/api/admin/site-content/home/hero"},
                {"POST", "/api/admin/site-content/home/hero/publish"},
                {"GET", "/api/admin/site-content/home/hero/history"},
                {"POST", "/api/admin/site-content/home/hero/restore/1"},
                {"GET", "/api/admin/media"},
        };
        for (String[] c : calls) {
            HttpMethod m = HttpMethod.valueOf(c[0]);
            Object body = m == HttpMethod.PUT ? Map.of("visible", true) : null;
            assertThat(raw(m, userToken, c[1], body).getStatus()).as("USER " + c[1]).isEqualTo(403);
            assertThat(raw(m, null, c[1], body).getStatus()).as("anonymous " + c[1]).isEqualTo(401);
        }
        assertThat(upload(userToken, "a.png", "image/png", png()).getStatus()).isEqualTo(403);
        assertThat(upload(null, "a.png", "image/png", png()).getStatus()).isEqualTo(401);
        // the public API is open
        get(null, "/api/public/site-content/home", 200);
    }

    // ------------------------------------------------------------------ V6 demo content migration

    @Test
    void demoContentMigrationUpdatesUntouchedSectionsAndLeavesEditedOnesAlone() throws Exception {
        String script = new String(getClass().getResourceAsStream("/db/migration/postgresql/V6__demo_site_content.sql").readAllBytes(), StandardCharsets.UTF_8);
        // new sections exist as published version 1 with a history row, and satisfy the schema
        for (String s : new String[]{"subjects", "faq"}) {
            assertThat(jdbc.queryForObject("select published_version from site_content where page='home' and section=?", Integer.class, s)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from site_content_history h join site_content c on c.id=h.site_content_id where c.page='home' and c.section=?", Integer.class, s)).isEqualTo(1);
        }
        var tx = new org.springframework.transaction.support.TransactionTemplate(txManager);
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            String old = "{\"visible\":true,\"headline\":\"OLD SEED\"}";
            // simulate the pre-V6 state: hero untouched (v1, draft = published); cta edited by an admin (draft differs); about published twice
            for (String sec : new String[]{"hero", "cta"}) {
                jdbc.update("delete from site_content_history where version > 1 and site_content_id = (select id from site_content where page='home' and section=?)", sec);
                jdbc.update("update site_content set published_version=1, draft_json=?, published_json=? where page='home' and section=?", old, old, sec);
            }
            jdbc.update("update site_content set draft_json='{\"visible\":true,\"headline\":\"ADMIN DRAFT\"}' where page='home' and section='cta'");
            jdbc.update("delete from site_content_history where version > 1 and site_content_id = (select id from site_content where page='about' and section='main')");
            jdbc.update("update site_content set published_version=2, draft_json=?, published_json=? where page='about' and section='main'", "{\"visible\":true,\"title\":\"ADMIN ABOUT\"}", "{\"visible\":true,\"title\":\"ADMIN ABOUT\"}");
            jdbc.update("delete from site_content_history where site_content_id = (select id from site_content where page='home' and section='faq')");
            jdbc.update("delete from site_content where page='home' and section='faq'");

            jdbc.execute(script);

            Map<String, Object> hero = jdbc.queryForMap("select published_version, draft_json, published_json from site_content where page='home' and section='hero'");
            assertThat(hero.get("published_version")).isEqualTo(2);
            assertThat(hero.get("draft_json").toString()).isEqualTo(hero.get("published_json").toString()).doesNotContain("OLD SEED").contains("headline");
            assertThat(jdbc.queryForObject("select count(*) from site_content_history h join site_content c on c.id=h.site_content_id where c.page='home' and c.section='hero' and h.version=2", Integer.class)).isEqualTo(1);

            Map<String, Object> cta = jdbc.queryForMap("select published_version, draft_json, published_json from site_content where page='home' and section='cta'");
            assertThat(cta.get("published_version")).isEqualTo(1);
            assertThat(cta.get("draft_json").toString()).contains("ADMIN DRAFT");
            assertThat(cta.get("published_json").toString()).contains("OLD SEED");

            Map<String, Object> about = jdbc.queryForMap("select published_version, published_json from site_content where page='about' and section='main'");
            assertThat(about.get("published_version")).isEqualTo(2);
            assertThat(about.get("published_json").toString()).contains("ADMIN ABOUT");

            // a missing new section is recreated, an existing one is left alone (ON CONFLICT DO NOTHING)
            assertThat(jdbc.queryForObject("select published_version from site_content where page='home' and section='faq'", Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from site_content where page='home' and section='subjects'", Integer.class)).isEqualTo(1);
        });
    }

    // ------------------------------------------------------------------ V9 creator page copy

    @Test
    void creatorPageCopyMigrationUpdatesOnlyTheUntouchedV6Seed() throws Exception {
        String script = new String(getClass().getResourceAsStream("/db/migration/postgresql/V9__creator_page_copy.sql").readAllBytes(), StandardCharsets.UTF_8);
        var tx = new org.springframework.transaction.support.TransactionTemplate(txManager);
        String old = "{\"visible\":true,\"title\":\"Become a creator\",\"intro\":\"Creator tools will arrive in a later release.\"}";
        // untouched V6 state: version 2, draft = published, old intro -> updated to version 3 with a history row
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbc.update("delete from site_content_history where version > 2 and site_content_id = (select id from site_content where page='become_creator' and section='main')");
            jdbc.update("update site_content set published_version=2, draft_json=?, published_json=? where page='become_creator' and section='main'", old, old);
            jdbc.execute(script);
            Map<String, Object> row = jdbc.queryForMap("select published_version, draft_json, published_json from site_content where page='become_creator' and section='main'");
            assertThat(row.get("published_version")).isEqualTo(3);
            assertThat(row.get("draft_json").toString()).isEqualTo(row.get("published_json").toString()).contains("free creator profile").doesNotContain("later release");
            assertThat(jdbc.queryForObject("select count(*) from site_content_history h join site_content c on c.id=h.site_content_id where c.page='become_creator' and c.section='main' and h.version=3", Integer.class)).isEqualTo(1);
        });
        // edited by an administrator (draft differs, or published further): left alone
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbc.update("update site_content set published_version=2, draft_json=?, published_json=? where page='become_creator' and section='main'", "{\"visible\":true,\"title\":\"ADMIN DRAFT\"}", old);
            jdbc.execute(script);
            assertThat(jdbc.queryForObject("select published_version from site_content where page='become_creator' and section='main'", Integer.class)).isEqualTo(2);
            assertThat(jdbc.queryForObject("select draft_json from site_content where page='become_creator' and section='main'", String.class)).contains("ADMIN DRAFT");
        });
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbc.update("update site_content set published_version=3, draft_json=?, published_json=? where page='become_creator' and section='main'", old, old);
            jdbc.execute(script);
            assertThat(jdbc.queryForObject("select published_version from site_content where page='become_creator' and section='main'", Integer.class)).isEqualTo(3);
        });
    }

    // ------------------------------------------------------------------ util

    JsonNode findSection(JsonNode adminPage, String section) {
        for (JsonNode s : adminPage.get("sections")) if (s.get("section").asText().equals(section)) return s;
        throw new AssertionError("section not found: " + section);
    }
}
