package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** Helpers for the Phase 12 learning tests: colleges with members, uploads, small PDFs and images. */
@org.junit.jupiter.api.Tag("integration")
@org.springframework.boot.test.context.SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "spring.datasource.hikari.maximum-pool-size=4",
        "app.bootstrap.admin-username=",
        "app.public-base-url=https://quiz.example",
        "app.frontend.index-path=target/learning-seo-index.html",
        "app.learning.home-cache-seconds=0"
})
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
abstract class LearningTestBase extends PaymentsTestBase {

    // One context for every learning integration test class (same properties, same media folder), so the database keeps its connections.
    static final java.nio.file.Path INDEX = java.nio.file.Path.of("target/learning-seo-index.html");
    static java.nio.file.Path mediaDir;

    static {
        try {
            java.nio.file.Files.createDirectories(INDEX.getParent());
            java.nio.file.Files.writeString(INDEX, "<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\" /><title>Quiz Master</title></head><body><div id=\"root\"></div></body></html>",
                    StandardCharsets.UTF_8);
            mediaDir = java.nio.file.Files.createTempDirectory("qm-learning-test");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @org.springframework.test.context.DynamicPropertySource
    static void learningProps(org.springframework.test.context.DynamicPropertyRegistry registry) {
        registry.add("app.media.dir", () -> mediaDir.toString());
    }

    /**
     * The learning mails go to every active admin of the shared test schema (it grows with every run), and nothing here sends them.
     * They are removed before and after the class so they never queue up in front of the mails other test classes wait for.
     */
    @org.junit.jupiter.api.BeforeAll
    @org.junit.jupiter.api.AfterAll
    void clearLearningMails() {
        jdbc.update("delete from email_outbox where template like 'learning-%' and status = 'QUEUED'");
    }

    record College(long id, Person admin) {}

    /** A member of a college with the department ids they belong to (the first one is {@code deptId}). */
    record Member(String username, String token, long id, long deptId, List<Long> deptIds) {}

    College newCollege() throws Exception {
        String user = uniq("cadm");
        JsonNode created = post(adminToken, "/api/admin/organisations", Map.of("name", "Learn College " + uniq("n"),
                "contactEmail", "c@example.test", "contactPhone", "0123456789", "address", "Main road",
                "collegeAdmin", Map.of("firstName", "Cora", "lastName", "Admin", "email", user + "@example.test", "username", user)), 200);
        String temp = created.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        String token = login(user, PW).get("jwtToken").asText();
        return new College(created.at("/organisation/id").asLong(), new Person(user, token, userId(user)));
    }

    long userId(String username) {
        return jdbc.queryForObject("select user_id from users where username = ?", Long.class, username);
    }

    long dept(College c, String name) throws Exception {
        return post(c.admin().token(), "/api/org/departments", Map.of("name", name + " " + uniq("d")), 200).get("id").asLong();
    }

    /** A TEACHER or STUDENT in the given departments (a fresh department when none is given). */
    Member member(College c, String role, long... depts) throws Exception {
        List<Long> ids = new java.util.ArrayList<>();
        if (depts.length == 0) ids.add(dept(c, "Dept")); else for (long d : depts) ids.add(d);
        String user = uniq(role.toLowerCase().substring(0, 3));
        Map<String, Object> body = new HashMap<>(Map.of("firstName", "Mem", "lastName", "Ber", "email", user + "@example.test",
                "username", user, "role", role, "departmentIds", ids));
        if (role.equals("STUDENT")) body.put("registrationNo", "R" + uniq("r"));
        JsonNode r = post(c.admin().token(), "/api/org/members", body, 200);
        String temp = r.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return new Member(user, login(user, PW).get("jwtToken").asText(), userId(user), ids.get(0), ids);
    }

    /** The body of a create or save request: a blog or tutorial with text, or a note without a body. */
    Map<String, Object> body(String kind, String title) {
        Map<String, Object> b = new HashMap<>();
        b.put("kind", kind);
        b.put("title", title);
        b.put("summary", "About " + title);
        if (!kind.equals("NOTE")) b.put("bodyHtml", "<p>Hello <strong>readers</strong> of " + title + "</p>");
        return b;
    }

    long create(String token, String kind, String title) throws Exception {
        return post(token, "/api/learning/items", body(kind, title), 200).get("id").asLong();
    }

    JsonNode act(String token, long id, String action, int status) throws Exception {
        return post(token, "/api/learning/items/" + id + "/" + action, null, status);
    }

    /** Creates a creator blog, submits it and has the admin approve it: a live public item. Returns its id. */
    long publishedBlog(Creator c, String title) throws Exception {
        long id = create(c.token(), "BLOG", title);
        act(c.token(), id, "submit", 200);
        post(adminToken, "/api/admin/learning/" + id + "/approve", null, 200);
        return id;
    }

    String slugOf(long id) {
        return jdbc.queryForObject("select slug from learning_item where id = ?", String.class, id);
    }

    String status(long id) {
        return jdbc.queryForObject("select status from learning_item where id = ?", String.class, id);
    }

    JsonNode upload(HttpMethod method, String token, String url, String filename, String contentType, byte[] bytes, int expected) throws Exception {
        MockHttpServletRequestBuilder b = multipart(method, url).file(new MockMultipartFile("file", filename, contentType, bytes));
        if (token != null) b.header("Authorization", "Bearer " + token);
        var res = mvc.perform(b).andReturn().getResponse();
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as("%s %s -> %s", method, url, text).isEqualTo(expected);
        return text.isBlank() ? json.createObjectNode() : json.readTree(text);
    }

    JsonNode putFile(String token, long id, byte[] pdf, int expected) throws Exception {
        return upload(HttpMethod.PUT, token, "/api/learning/items/" + id + "/file", "notes.pdf", "application/pdf", pdf, expected);
    }

    byte[] rawGet(String token, String url, int expectedStatus) throws Exception {
        MockHttpServletResponse res = raw(token, url);
        assertThat(res.getStatus()).as("GET %s", url).isEqualTo(expectedStatus);
        return res.getContentAsByteArray();
    }

    /** A real, tiny PDF with the given number of pages (each with a line of text). */
    static byte[] pdf(int pages, String text) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        com.lowagie.text.Document doc = new com.lowagie.text.Document();
        com.lowagie.text.pdf.PdfWriter.getInstance(doc, out);
        doc.open();
        for (int p = 1; p <= pages; p++) {
            if (p > 1) doc.newPage();
            doc.add(new com.lowagie.text.Paragraph(text + " page " + p));
        }
        doc.close();
        return out.toByteArray();
    }

    /** A PNG of noise (hard to compress) of roughly the given size, for the media quota. */
    static byte[] noisePng(int side) throws Exception {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(side, side, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.util.Random rnd = new java.util.Random(7);
        for (int x = 0; x < side; x++) for (int y = 0; y < side; y++) img.setRGB(x, y, rnd.nextInt(0xFFFFFF));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    static byte[] smallPng() throws Exception {
        return noisePng(8);
    }

    List<String> ids(JsonNode page, String field) {
        List<String> out = new java.util.ArrayList<>();
        page.get("items").forEach(i -> out.add(i.get(field).asText()));
        return out;
    }

    List<Long> idsOf(JsonNode page) {
        List<Long> out = new java.util.ArrayList<>();
        page.get("items").forEach(i -> out.add(i.get("id").asLong()));
        return out;
    }

    /** The email address of the platform admin the test signed in as. */
    String adminEmail() throws Exception {
        return get(adminToken, "/api/me", 200).at("/user/email").asText();
    }
}
