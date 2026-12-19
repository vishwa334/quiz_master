package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Helpers shared by the Phase 11 payment integration tests (real JWTs, real PostgreSQL schema "it_test"). */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class PaymentsTestBase {

    static final String PW = "Passw0rd!2026";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    final AtomicInteger seq = new AtomicInteger();
    String adminToken;

    record Person(String username, String token, long id) {}
    record Creator(long orgId, String token, long userId) {}

    @BeforeAll
    void createPlatformAdmin() throws Exception {
        String name = uniq("padm");
        User u = new User();
        u.setUsername(name);
        u.setEmail(name + "@example.test");
        u.setFirstName("Platform");
        u.setPassword(encoder.encode(PW));
        u.setActive(true);
        Set<Role> r = new HashSet<>();
        r.add(roles.findById("ADMIN").orElseThrow());
        u.setRoles(r);
        users.save(u);
        adminToken = login(name, PW).get("jwtToken").asText();
    }

    String uniq(String prefix) {
        return prefix + run + seq.incrementAndGet();
    }

    JsonNode send(HttpMethod method, String token, String url, Object body, int expected) throws Exception {
        MockHttpServletRequestBuilder b = request(method, java.net.URI.create(url));
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json.writeValueAsString(body));
        var res = mvc.perform(b).andReturn().getResponse();
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as("%s %s -> %s", method, url, text).isEqualTo(expected);
        return text.isBlank() ? json.createObjectNode() : json.readTree(text);
    }

    JsonNode get(String tok, String url, int status) throws Exception { return send(HttpMethod.GET, tok, url, null, status); }
    JsonNode post(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.POST, tok, url, body, status); }
    JsonNode put(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.PUT, tok, url, body, status); }
    JsonNode delete(String tok, String url, int status) throws Exception { return send(HttpMethod.DELETE, tok, url, null, status); }

    MockHttpServletResponse raw(String token, String url) throws Exception {
        MockHttpServletRequestBuilder b = request(HttpMethod.GET, java.net.URI.create(url));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mvc.perform(b).andReturn().getResponse();
    }

    JsonNode login(String identifier, String password) throws Exception {
        return post(null, "/api/login", Map.of("username", identifier, "password", password), 200);
    }

    String code(JsonNode body) {
        return body.path("error").path("code").asText();
    }

    int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    long money(String sql, Object... args) {
        Long v = jdbc.queryForObject(sql, Long.class, args);
        return v == null ? 0 : v;
    }

    Person registerUser() throws Exception {
        String user = uniq("buy");
        post(null, "/api/register", Map.of("firstName", "Buy", "lastName", "Er", "username", user, "password", PW, "email", user + "@example.test"), 200);
        String token = login(user, PW).get("jwtToken").asText();
        return new Person(user, token, jdbc.queryForObject("select user_id from users where username = ?", Long.class, user));
    }

    Creator newCreator() throws Exception {
        Person p = registerUser();
        JsonNode r = post(p.token(), "/api/me/creator", Map.of("displayName", "Creator " + p.username(), "slug", "q-" + run + seq.incrementAndGet()), 200);
        return new Creator(r.get("organisationId").asLong(), r.get("jwtToken").asText(), p.id());
    }

    Map<String, Object> single(String text) {
        return Map.of("type", "SINGLE_CHOICE", "content", text, "explanation", "Because Beta is right", "options", List.of(
                Map.of("text", "Alpha", "correct", false), Map.of("text", "Beta", "correct", true), Map.of("text", "Gamma", "correct", false)));
    }

    /** A DRAFT PUBLIC quiz of the creator with one question and the price. */
    long draftPaid(String token, String title, long pricePaise) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("title", title, "description", "About " + title, "durationMinutes", 20));
        body.put("visibility", "PUBLIC");
        if (pricePaise > 0) body.put("pricePaise", pricePaise);
        long id = post(token, "/api/org/quizzes", body, 200).get("id").asLong();
        post(token, "/api/org/quizzes/" + id + "/questions/new", single("Secret question " + uniq("x")), 200);
        return id;
    }

    long publishedPaid(String token, String title, long pricePaise) throws Exception {
        long id = draftPaid(token, title, pricePaise);
        post(token, "/api/org/quizzes/" + id + "/publish", null, 200);
        return id;
    }

    static String pdfText(byte[] pdf) throws Exception {
        com.lowagie.text.pdf.PdfReader r = new com.lowagie.text.pdf.PdfReader(pdf);
        try {
            StringBuilder b = new StringBuilder();
            com.lowagie.text.pdf.parser.PdfTextExtractor x = new com.lowagie.text.pdf.parser.PdfTextExtractor(r);
            for (int p = 1; p <= r.getNumberOfPages(); p++) b.append(x.getTextFromPage(p)).append('\n');
            return b.toString();
        } finally {
            r.close();
        }
    }

    String emailOf(Person p) {
        return p.username() + "@example.test";
    }

    int mails(String template, String to) {
        return count("select count(*) from email_outbox where template = ? and to_address = ?", template, to);
    }
}
