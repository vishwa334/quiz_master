package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.PublicHomeCache;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 7 (public quiz landing pages) end to end on the real PostgreSQL schema "it_test" with real JWTs: public links and
 * their history, the public read APIs and their 404 rules, explore filters and paging, popularity, the home rows and their
 * cache, the admin's featured quizzes, taking a free public quiz, the server-rendered meta pages, the sitemap and robots.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username=",
        "app.public-base-url=https://quiz.example",
        "app.frontend.index-path=target/seo-test-index.html"
})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PublicQuizIntegrationTest {

    static final String PW = "Passw0rd!2026";
    static final Path INDEX = Path.of("target/seo-test-index.html");
    static final String INDEX_HTML = "<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\" />"
            + "<meta name=\"description\" content=\"Old description\" /><title>Quiz Master</title></head>"
            + "<body><div id=\"root\"></div></body></html>";

    static {
        writeIndex();
    }

    static void writeIndex() {
        try {
            Files.createDirectories(INDEX.getParent());
            Files.writeString(INDEX, INDEX_HTML, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired PublicHomeCache homeCache;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    final AtomicInteger seq = new AtomicInteger();
    String adminToken;

    record Person(String username, String token) {}
    record Creator(long orgId, String token, String slug) {}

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

    // ------------------------------------------------------------------ helpers

    String uniq(String prefix) {
        return prefix + run + seq.incrementAndGet();
    }

    JsonNode send(HttpMethod method, String token, String url, Object body, int expected) throws Exception {
        MockHttpServletRequestBuilder b = request(method, java.net.URI.create(url)); // the url is already percent-encoded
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

    /** Raw answer (status, headers, text) of a page that is not JSON. */
    MockHttpServletResponse raw(HttpMethod method, String url) throws Exception {
        return mvc.perform(request(method, java.net.URI.create(url))).andReturn().getResponse();
    }

    String text(MockHttpServletResponse res) throws Exception {
        return res.getContentAsString(StandardCharsets.UTF_8);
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

    Creator newCreator() throws Exception {
        String user = uniq("cre");
        post(null, "/api/register", Map.of("firstName", "Cre", "lastName", "Ator", "username", user, "password", PW, "email", user + "@example.test"), 200);
        String t = login(user, PW).get("jwtToken").asText();
        String slug = "q-" + run + seq.incrementAndGet();
        JsonNode r = post(t, "/api/me/creator", Map.of("displayName", "Creator " + user, "slug", slug), 200);
        return new Creator(r.get("organisationId").asLong(), r.get("jwtToken").asText(), slug);
    }

    /** A new college with its admin signed in (password already changed). */
    String newCollegeAdminToken() throws Exception {
        String user = uniq("cadm");
        JsonNode created = post(adminToken, "/api/admin/organisations", Map.of("name", "Public College " + uniq("n"),
                "contactEmail", "c@example.test", "contactPhone", "0123456789", "address", "Main road",
                "collegeAdmin", Map.of("firstName", "Cora", "lastName", "Admin", "email", user + "@example.test", "username", user)), 200);
        String temp = created.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return login(user, PW).get("jwtToken").asText();
    }

    static String enc(String s) {
        return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    Person registerUser() throws Exception {
        String user = uniq("stu");
        post(null, "/api/register", Map.of("firstName", "Stu", "lastName", "Dent", "username", user, "password", PW, "email", user + "@example.test"), 200);
        return new Person(user, login(user, PW).get("jwtToken").asText());
    }

    long userId(Person p) {
        return jdbc.queryForObject("select user_id from users where username = ?", Long.class, p.username());
    }

    Map<String, Object> single(String text) {
        return Map.of("type", "SINGLE_CHOICE", "content", text, "explanation", "Because Beta is right", "options", List.of(
                Map.of("text", "Alpha", "correct", false), Map.of("text", "Beta", "correct", true), Map.of("text", "Gamma", "correct", false)));
    }

    Map<String, Object> quizBody(String title) {
        return new HashMap<>(Map.of("title", title, "description", "About " + title, "durationMinutes", 20));
    }

    /** A PUBLIC DRAFT quiz of the creator with one question; extra fields (categoryId, difficulty, pricePaise...) are merged in. */
    long draftPublic(String token, String title, Map<String, Object> extra) throws Exception {
        Map<String, Object> body = quizBody(title);
        body.put("visibility", "PUBLIC");
        body.putAll(extra);
        long id = post(token, "/api/org/quizzes", body, 200).get("id").asLong();
        post(token, "/api/org/quizzes/" + id + "/questions/new", single("Secret question " + uniq("x")), 200);
        return id;
    }

    long draftPublic(String token, String title) throws Exception {
        return draftPublic(token, title, Map.of());
    }

    long publishedPublic(String token, String title, Map<String, Object> extra) throws Exception {
        long id = draftPublic(token, title, extra);
        post(token, "/api/org/quizzes/" + id + "/publish", null, 200);
        return id;
    }

    long publishedPublic(String token, String title) throws Exception {
        return publishedPublic(token, title, Map.of());
    }

    String publicSlug(long quizId) {
        return jdbc.queryForObject("select public_slug from quizzes where quiz_id = ?", String.class, quizId);
    }

    List<Long> ids(JsonNode items) {
        List<Long> out = new ArrayList<>();
        items.forEach(i -> out.add(i.get("id").asLong()));
        return out;
    }

    /** Every page of the explore list (follows nextCursor). */
    List<Long> exploreAll(String query, int limit) throws Exception {
        List<Long> out = new ArrayList<>();
        String cursor = null;
        do {
            JsonNode page = get(null, "/api/public/quizzes?limit=" + limit + (query.isEmpty() ? "" : "&" + query) + (cursor == null ? "" : "&cursor=" + cursor), 200);
            out.addAll(ids(page.get("items")));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asText();
        } while (cursor != null);
        return out;
    }

    void window(long quizId, Instant starts, Instant ends) {
        jdbc.update("update quizzes set starts_at = ?, ends_at = ? where quiz_id = ?",
                starts == null ? null : Timestamp.from(starts), ends == null ? null : Timestamp.from(ends), quizId);
    }

    void fieldNames(JsonNode n, Set<String> out) {
        if (n.isObject()) n.fields().forEachRemaining(e -> {
            out.add(e.getKey());
            fieldNames(e.getValue(), out);
        });
        else if (n.isArray()) n.forEach(c -> fieldNames(c, out));
    }

    void attempts(long quizId, long userId, int count, String interval) {
        jdbc.update("insert into quiz_results (user_id, total_obtained_marks, attempt_datetime, quiz_quiz_id, attempted_at) "
                + "select ?, 5, '2026-12-18 10:00:00', ?, now() - cast(? as interval) from generate_series(1, ?)", userId, quizId, interval, count);
    }

    // ------------------------------------------------------------------ 1. public link

    @Test
    void thePublicLinkIsCreatedOnPublishWithCollisionSuffixesAndKeptWhenUnpublished() throws Exception {
        Creator c1 = newCreator(), c2 = newCreator();
        String title = "Link test " + uniq("t");
        long q1 = draftPublic(c1.token(), title);
        assertThat(publicSlug(q1)).as("a draft has no public link yet").isNull();

        post(c1.token(), "/api/org/quizzes/" + q1 + "/publish", null, 200);
        String base = publicSlug(q1);
        assertThat(base).startsWith("link-test-t");

        // another owner, same title: the next free name; a third one gets the next again
        long q2 = publishedPublic(c2.token(), title);
        assertThat(publicSlug(q2)).isEqualTo(base + "-2");
        long q3 = publishedPublic(newCreator().token(), title);
        assertThat(publicSlug(q3)).isEqualTo(base + "-3");

        // the staff view carries the link and its address
        JsonNode view = get(c1.token(), "/api/org/quizzes/" + q1, 200);
        assertThat(view.get("publicSlug").asText()).isEqualTo(base);
        assertThat(view.get("publicUrl").asText()).isEqualTo("https://quiz.example/quiz/" + base);
        assertThat(view.get("canChangePublicSlug").asBoolean()).isTrue();

        // unpublish keeps the link reserved; the page is gone until it is published again, then it is the same link
        post(c2.token(), "/api/org/quizzes/" + q2 + "/unpublish", null, 200);
        assertThat(publicSlug(q2)).isEqualTo(base + "-2");
        get(null, "/api/public/quizzes/" + base + "-2", 404);
        post(c2.token(), "/api/org/quizzes/" + q2 + "/publish", null, 200);
        assertThat(publicSlug(q2)).isEqualTo(base + "-2");
        get(null, "/api/public/quizzes/" + base + "-2", 200);

        // a quiz that is not PUBLIC gets no link when published
        Map<String, Object> priv = quizBody("Private " + uniq("p"));
        priv.put("visibility", "PRIVATE");
        long p = post(c1.token(), "/api/org/quizzes", priv, 200).get("id").asLong();
        post(c1.token(), "/api/org/quizzes/" + p + "/questions/new", single("Q " + uniq("x")), 200);
        post(c1.token(), "/api/org/quizzes/" + p + "/publish", null, 200);
        assertThat(publicSlug(p)).isNull();
        // ... until it becomes PUBLIC while published
        Map<String, Object> edit = quizBody("Private " + uniq("p"));
        edit.put("visibility", "PUBLIC");
        put(c1.token(), "/api/org/quizzes/" + p, edit, 200);
        assertThat(publicSlug(p)).isNotNull();
        get(null, "/api/public/quizzes/" + publicSlug(p), 200);
    }

    @Test
    void theOwnerChangesTheLinkOncePer30DaysTheOldLinkRedirectsAndNobodyElseCanTakeIt() throws Exception {
        Creator c = newCreator(), other = newCreator();
        long q = publishedPublic(c.token(), "Rename me " + uniq("r"));
        long otherQuiz = publishedPublic(other.token(), "Other " + uniq("o"));
        String old = publicSlug(q), neu = "fresh-" + uniq("n");
        String check = "/api/org/quizzes/public-slug-available?slug=";

        // live availability check (own quiz = CURRENT, another quiz's = TAKEN, bad format = INVALID)
        assertThat(get(c.token(), check + neu + "&quizId=" + q, 200).get("available").asBoolean()).isTrue();
        assertThat(get(c.token(), check + old + "&quizId=" + q, 200).get("reason").asText()).isEqualTo("CURRENT");
        assertThat(get(c.token(), check + publicSlug(otherQuiz) + "&quizId=" + q, 200).get("reason").asText()).isEqualTo("TAKEN");
        assertThat(get(c.token(), check + "Not%20valid!", 200).get("reason").asText()).isEqualTo("INVALID");
        get(other.token(), check + neu + "&quizId=" + q, 404); // another organisation's quiz
        get(null, check + neu, 401);
        get(registerUser().token(), check + neu, 403);

        // the first change is allowed at once
        JsonNode changed = put(c.token(), "/api/org/quizzes/" + q + "/public-slug", Map.of("slug", "  " + neu.toUpperCase() + " "), 200);
        assertThat(changed.get("publicSlug").asText()).isEqualTo(neu);
        assertThat(changed.get("canChangePublicSlug").asBoolean()).isFalse();
        assertThat(changed.get("nextPublicSlugChangeAt").asText()).isEqualTo(LocalDate.now(ZoneOffset.UTC).plusDays(30).toString());
        assertThat(count("select count(*) from quiz_slug_history where old_slug = ? and quiz_id = ?", old, q)).isEqualTo(1);

        // the old link redirects (API and the server-rendered page), the new one is the page
        assertThat(get(null, "/api/public/quizzes/" + old, 200).get("redirectTo").asText()).isEqualTo(neu);
        assertThat(get(null, "/api/public/quizzes/" + neu, 200).get("slug").asText()).isEqualTo(neu);
        MockHttpServletResponse moved = raw(HttpMethod.GET, "/quiz/" + old);
        assertThat(moved.getStatus()).isEqualTo(301);
        assertThat(moved.getHeader("Location")).isEqualTo("/quiz/" + neu);

        // a second change inside 30 days is refused with the date; another quiz cannot take the old link
        JsonNode soon = put(c.token(), "/api/org/quizzes/" + q + "/public-slug", Map.of("slug", "again-" + uniq("n")), 409);
        assertThat(code(soon)).isEqualTo("SLUG_CHANGE_TOO_SOON");
        assertThat(soon.at("/error/data/nextChangeAt").asText()).isEqualTo(LocalDate.now(ZoneOffset.UTC).plusDays(30).toString());
        assertThat(code(put(other.token(), "/api/org/quizzes/" + otherQuiz + "/public-slug", Map.of("slug", old), 409))).isEqualTo("SLUG_TAKEN");
        assertThat(get(other.token(), check + old + "&quizId=" + otherQuiz, 200).get("reason").asText()).isEqualTo("TAKEN");
        put(other.token(), "/api/org/quizzes/" + q + "/public-slug", Map.of("slug", "x-" + uniq("n")), 404);
        put(c.token(), "/api/org/quizzes/" + q + "/public-slug", Map.of("slug", "A B"), 400);

        // 31 days later the owner may take their own old link back: it is live again, the other one now redirects
        jdbc.update("update quizzes set public_slug_changed_at = now() - interval '31 days' where quiz_id = ?", q);
        assertThat(put(c.token(), "/api/org/quizzes/" + q + "/public-slug", Map.of("slug", old), 200).get("publicSlug").asText()).isEqualTo(old);
        assertThat(count("select count(*) from quiz_slug_history where old_slug = ?", old)).isZero();
        assertThat(get(null, "/api/public/quizzes/" + old, 200).get("slug").asText()).isEqualTo(old);
        assertThat(get(null, "/api/public/quizzes/" + neu, 200).get("redirectTo").asText()).isEqualTo(old);
        assertThat(count("select count(*) from audit_log where action = 'QUIZ_PUBLIC_SLUG_CHANGED' and target_id = ?", q)).isEqualTo(2);

        // a link can be reserved before publishing (not a change), and publishing keeps it; a non-public quiz has no link
        long draft = draftPublic(c.token(), "Reserve " + uniq("r"));
        String reserved = "reserved-" + uniq("n");
        assertThat(put(c.token(), "/api/org/quizzes/" + draft + "/public-slug", Map.of("slug", reserved), 200).get("publicSlug").asText()).isEqualTo(reserved);
        assertThat(count("select count(*) from quizzes where quiz_id = ? and public_slug_changed_at is null", draft)).isEqualTo(1);
        post(c.token(), "/api/org/quizzes/" + draft + "/publish", null, 200);
        assertThat(publicSlug(draft)).isEqualTo(reserved);
        Map<String, Object> priv = quizBody("Not public " + uniq("p"));
        priv.put("visibility", "PRIVATE");
        long privateQuiz = post(c.token(), "/api/org/quizzes", priv, 200).get("id").asLong();
        assertThat(code(put(c.token(), "/api/org/quizzes/" + privateQuiz + "/public-slug", Map.of("slug", "never-" + uniq("n")), 409))).isEqualTo("QUIZ_NOT_PUBLIC");
    }

    // ------------------------------------------------------------------ 2. public read API

    @Test
    void everythingThatIsNotPublicIsTheSame404() throws Exception {
        Creator c = newCreator(), gone = newCreator();
        long ok = publishedPublic(c.token(), "Visible " + uniq("v"));
        long draft = draftPublic(c.token(), "Draft " + uniq("d"));
        long archived = publishedPublic(c.token(), "Archived " + uniq("a"));
        post(c.token(), "/api/org/quizzes/" + archived + "/archive", null, 200);
        Map<String, Object> priv = quizBody("Private " + uniq("p"));
        priv.put("visibility", "PRIVATE");
        long privateQuiz = post(c.token(), "/api/org/quizzes", priv, 200).get("id").asLong();
        post(c.token(), "/api/org/quizzes/" + privateQuiz + "/questions/new", single("Q " + uniq("x")), 200);
        post(c.token(), "/api/org/quizzes/" + privateQuiz + "/publish", null, 200);
        // a college quiz for its own students (default visibility of a college)
        String college = newCollegeAdminToken();
        long orgQuiz = post(college, "/api/org/quizzes", quizBody("College " + uniq("k")), 200).get("id").asLong();
        post(college, "/api/org/quizzes/" + orgQuiz + "/questions/new", single("Q " + uniq("x")), 200);
        post(college, "/api/org/quizzes/" + orgQuiz + "/publish", null, 200);
        // a platform quiz for all members (default visibility of the platform admin)
        long members = post(adminToken, "/api/org/quizzes", quizBody("Members " + uniq("m")), 200).get("id").asLong();
        post(adminToken, "/api/org/quizzes/" + members + "/questions/new", single("Q " + uniq("x")), 200);
        post(adminToken, "/api/org/quizzes/" + members + "/publish", null, 200);
        // a quiz of a suspended creator
        long suspended = publishedPublic(gone.token(), "Suspended " + uniq("s"));
        String suspendedSlug = publicSlug(suspended);

        // The only reason these must not be reachable is their state, not a missing link: give each one a link by hand.
        Map<Long, String> hidden = new HashMap<>();
        for (long id : List.of(draft, archived, privateQuiz, orgQuiz, members)) {
            if (publicSlug(id) == null) jdbc.update("update quizzes set public_slug = ? where quiz_id = ?", "hand-" + uniq("h"), id);
            hidden.put(id, publicSlug(id));
        }
        JsonNode unknown = get(null, "/api/public/quizzes/no-such-" + uniq("u"), 404);
        assertThat(code(unknown)).isEqualTo("NOT_FOUND");
        for (Map.Entry<Long, String> e : hidden.entrySet()) {
            assertThat(get(null, "/api/public/quizzes/" + e.getValue(), 404)).as("quiz %d", e.getKey()).isEqualTo(unknown);
        }
        assertThat(get(null, "/api/public/quizzes/A_B", 404)).isEqualTo(unknown);

        // a visible quiz is a 200 for everyone, and its owner's suspension makes it the same 404 (and reactivation brings it back)
        assertThat(get(null, "/api/public/quizzes/" + publicSlug(ok), 200).get("title").asText()).startsWith("Visible");
        assertThat(get(null, "/api/public/quizzes/" + suspendedSlug, 200).get("id").asLong()).isEqualTo(suspended);
        post(adminToken, "/api/admin/creators/" + gone.orgId() + "/suspend", Map.of("reason", "test"), 200);
        assertThat(get(null, "/api/public/quizzes/" + suspendedSlug, 404)).isEqualTo(unknown);
        assertThat(exploreAll("ownerSlug=" + gone.slug(), 20)).isEmpty();
        post(adminToken, "/api/admin/creators/" + gone.orgId() + "/reactivate", null, 200);
        get(null, "/api/public/quizzes/" + suspendedSlug, 200);

        // none of the hidden ones are in the lists either
        List<Long> listed = exploreAll("ownerSlug=" + c.slug(), 20);
        assertThat(listed).containsExactly(ok);
    }

    @Test
    void publicResponsesNeverContainQuestionsOrAnswers() throws Exception {
        Creator c = newCreator();
        long id = publishedPublic(c.token(), "No leaks " + uniq("l"));
        String slug = publicSlug(id);
        homeCache.evict();
        List<JsonNode> bodies = List.of(get(null, "/api/public/quizzes/" + slug, 200),
                get(null, "/api/public/quizzes?ownerSlug=" + c.slug(), 200), get(null, "/api/public/home/quizzes", 200),
                get(registerUser().token(), "/api/me/quizzes/" + slug + "/status", 200));
        for (JsonNode body : bodies) {
            Set<String> names = new HashSet<>();
            fieldNames(body, names);
            assertThat(names).noneMatch(n -> {
                String l = n.toLowerCase();
                return l.contains("correct") || l.contains("answer") || l.contains("option") || l.contains("explanation")
                        || l.equals("questions") || l.equals("content") || l.equals("question");
            });
            String text = body.toString();
            assertThat(text).doesNotContain("Secret question").doesNotContain("Because Beta").doesNotContain("Gamma");
        }
        JsonNode detail = bodies.get(0);
        assertThat(detail.get("questionCount").asInt()).isEqualTo(1);
        assertThat(detail.get("totalMarks").decimalValue().intValue()).isEqualTo(5);
        assertThat(detail.get("free").asBoolean()).isTrue();
        assertThat(detail.get("shareUrl").asText()).isEqualTo("https://quiz.example/quiz/" + slug);
        assertThat(detail.at("/owner/type").asText()).isEqualTo("INDIVIDUAL");
        assertThat(detail.at("/owner/slug").asText()).isEqualTo(c.slug());
        assertThat(detail.at("/window/state").asText()).isEqualTo("OPEN");
        // no organisation id, email or author id
        Set<String> names = new HashSet<>();
        fieldNames(detail, names);
        assertThat(names).doesNotContain("ownerOrganisationId", "createdBy", "email", "organisationId");
    }

    // ------------------------------------------------------------------ 3. explore

    @Test
    void exploreFiltersSortAndKeysetPaging() throws Exception {
        Creator c = newCreator(), other = newCreator();
        String token = "zq" + run + seq.incrementAndGet();
        long catA = post(adminToken, "/api/admin/categories", Map.of("title", "Cat A " + uniq("c"), "description", "d"), 200).get("id").asLong();
        long catB = post(adminToken, "/api/admin/categories", Map.of("title", "Cat B " + uniq("c"), "description", "d"), 200).get("id").asLong();
        long subA = post(adminToken, "/api/admin/categories", Map.of("title", "Sub A " + uniq("c"), "parentId", catA), 200).get("id").asLong();

        long q1 = publishedPublic(c.token(), "Alpha physics " + token, Map.of("categoryId", catA, "difficulty", "EASY"));
        long q2 = publishedPublic(c.token(), "Beta physics " + token, Map.of("categoryId", catB, "difficulty", "MEDIUM"));
        long q3 = publishedPublic(c.token(), "Gamma chem " + token, Map.of("categoryId", catA, "difficulty", "HARD", "pricePaise", 4900));
        long q4 = publishedPublic(c.token(), "Delta " + token, Map.of("difficulty", "EASY"));
        long q5 = publishedPublic(c.token(), "Epsilon sub " + token, Map.of("categoryId", subA));
        long foreign = publishedPublic(other.token(), "Foreign " + token);
        String mine = "ownerSlug=" + c.slug() + "&";

        assertThat(exploreAll(mine + "q=" + token, 20)).containsExactly(q5, q4, q3, q2, q1); // newest published first
        assertThat(exploreAll("q=" + token, 20)).containsExactly(foreign, q5, q4, q3, q2, q1);
        assertThat(exploreAll(mine + "q=" + token + "&difficulty=EASY", 20)).containsExactly(q4, q1);
        assertThat(exploreAll(mine + "q=" + token + "&free=true", 20)).containsExactly(q5, q4, q2, q1);
        assertThat(exploreAll(mine + "q=" + token + "&free=false", 20)).containsExactly(q3);
        assertThat(exploreAll(mine + "q=" + token + "&categoryId=" + catA, 20)).containsExactly(q5, q3, q1); // includes the subcategory
        assertThat(exploreAll(mine + "q=" + token + "&categoryId=" + subA, 20)).containsExactly(q5);
        assertThat(exploreAll(mine + "q=ALPHA", 20)).containsExactly(q1); // case-insensitive, title
        assertThat(exploreAll(mine + "q=About%20Gamma", 20)).containsExactly(q3); // description too
        assertThat(exploreAll(mine + "q=%25", 20)).isEmpty(); // a wildcard is just a character
        assertThat(exploreAll("ownerSlug=" + other.slug(), 20)).containsExactly(foreign);
        assertThat(exploreAll("ownerSlug=nobody-" + run, 20)).isEmpty();

        // keyset paging: pages of two, no repeats, no gaps, the cursor of a finished list is null
        JsonNode first = get(null, "/api/public/quizzes?" + mine + "q=" + token + "&limit=2", 200);
        assertThat(ids(first.get("items"))).containsExactly(q5, q4);
        assertThat(first.get("nextCursor").isNull()).isFalse();
        assertThat(exploreAll(mine + "q=" + token, 2)).containsExactly(q5, q4, q3, q2, q1);
        assertThat(get(null, "/api/public/quizzes?" + mine + "q=" + token + "&limit=5", 200).get("nextCursor").isNull()).isTrue();

        // a card has what the grid shows and nothing else
        JsonNode paid = get(null, "/api/public/quizzes?" + mine + "free=false&q=" + token, 200).get("items").get(0);
        assertThat(paid.get("slug").asText()).isEqualTo(publicSlug(q3));
        assertThat(paid.get("pricePaise").asLong()).isEqualTo(4900);
        assertThat(paid.get("free").asBoolean()).isFalse();
        assertThat(paid.get("difficulty").asText()).isEqualTo("HARD");
        assertThat(paid.get("categoryId").asLong()).isEqualTo(catA);
        assertThat(paid.at("/owner/name").asText()).startsWith("Creator ");
        assertThat(paid.get("summary").asText()).startsWith("About Gamma");

        // bad input is a 400, never a 500
        get(null, "/api/public/quizzes?limit=51", 400);
        get(null, "/api/public/quizzes?limit=0", 400);
        get(null, "/api/public/quizzes?cursor=nonsense", 400);
        get(null, "/api/public/quizzes?sort=weird", 400);
        get(null, "/api/public/quizzes?difficulty=IMPOSSIBLE", 400);
        String latestCursor = first.get("nextCursor").asText();
        get(null, "/api/public/quizzes?sort=popular&cursor=" + latestCursor, 400); // a cursor belongs to its sort
    }

    @Test
    void popularMeansTheMostAttemptsInTheLast30Days() throws Exception {
        Creator c = newCreator();
        Person p = registerUser();
        long uid = userId(p);
        long p1 = publishedPublic(c.token(), "Pop one " + uniq("p"));
        long p2 = publishedPublic(c.token(), "Pop two " + uniq("p"));
        long p3 = publishedPublic(c.token(), "Pop three " + uniq("p"));
        long p4 = publishedPublic(c.token(), "Pop four " + uniq("p"));
        long top = publishedPublic(c.token(), "Pop top " + uniq("p"));
        attempts(p1, uid, 1, "1 hour");
        attempts(p1, uid, 5, "40 days");      // old attempts do not count
        attempts(p2, uid, 3, "2 days");
        attempts(p3, uid, 2, "31 days");      // none recent
        attempts(p4, uid, 1, "3 days");       // ties with p1: the newer quiz first
        attempts(top, uid, 200, "1 day");
        jdbc.update("insert into quiz_results (user_id, total_obtained_marks, attempt_datetime, quiz_quiz_id, attempted_at) values (?, 5, 'unreadable', ?, null)", uid, p3);

        String mine = "ownerSlug=" + c.slug() + "&sort=popular";
        assertThat(exploreAll(mine, 20)).containsExactly(top, p2, p4, p1, p3);
        assertThat(exploreAll(mine, 1)).containsExactly(top, p2, p4, p1, p3); // paging across the ties
        assertThat(exploreAll(mine, 2)).containsExactly(top, p2, p4, p1, p3);

        // the home row only has quizzes with recent attempts, most attempted first
        homeCache.evict();
        List<Long> popular = ids(get(null, "/api/public/home/quizzes", 200).get("popular"));
        assertThat(popular).hasSizeLessThanOrEqualTo(8).startsWith(top).doesNotContain(p3);
    }

    // ------------------------------------------------------------------ 4. home rows and cache

    @Test
    void homeRowsAreCachedAndEvictedWhenTheContentChanges() throws Exception {
        Creator c = newCreator();
        put(adminToken, "/api/admin/featured-quizzes", Map.of("quizIds", List.of()), 200);
        long a = publishedPublic(c.token(), "Home one " + uniq("h"));
        homeCache.evict();

        JsonNode home = get(null, "/api/public/home/quizzes", 200);
        assertThat(ids(home.get("latest")).get(0)).isEqualTo(a);
        for (String row : List.of("featured", "popular", "latest")) assertThat(home.get(row).size()).isLessThanOrEqualTo(8);
        assertThat(home.get("featured")).isEmpty();

        // the rows come from the cache for 60 seconds: a change that bypasses the application is not seen ...
        jdbc.update("update quizzes set title = 'Changed behind the cache' where quiz_id = ?", a);
        assertThat(get(null, "/api/public/home/quizzes", 200).get("latest").get(0).get("title").asText()).startsWith("Home one");
        // ... but publishing evicts it at once (after the commit)
        long b = publishedPublic(c.token(), "Home two " + uniq("h"));
        JsonNode fresh = get(null, "/api/public/home/quizzes", 200);
        assertThat(ids(fresh.get("latest")).subList(0, 2)).containsExactly(b, a);
        assertThat(fresh.get("latest").get(1).get("title").asText()).isEqualTo("Changed behind the cache");

        // unpublish and archive evict too
        post(c.token(), "/api/org/quizzes/" + b + "/unpublish", null, 200);
        assertThat(ids(get(null, "/api/public/home/quizzes", 200).get("latest"))).doesNotContain(b);
        post(c.token(), "/api/org/quizzes/" + a + "/archive", null, 200);
        assertThat(ids(get(null, "/api/public/home/quizzes", 200).get("latest"))).doesNotContain(a);
    }

    // ------------------------------------------------------------------ 5. featured (admin)

    @Test
    void featuredQuizzesAreAdminPinnedEligibleOnlyAndUnpinnedAutomatically() throws Exception {
        Creator c = newCreator(), c2 = newCreator();
        put(adminToken, "/api/admin/featured-quizzes", Map.of("quizIds", List.of()), 200);
        long pinA = publishedPublic(c.token(), "Pin A " + uniq("f"));
        long pinB = publishedPublic(c.token(), "Pin B " + uniq("f"));
        String pinCTitle = "Pin C " + uniq("f");
        long pinC = publishedPublic(c.token(), pinCTitle);
        long draft = draftPublic(c.token(), "Pin draft " + uniq("f"));
        Map<String, Object> priv = quizBody("Pin private " + uniq("f"));
        priv.put("visibility", "PRIVATE");
        long privateQuiz = post(c.token(), "/api/org/quizzes", priv, 200).get("id").asLong();
        post(c.token(), "/api/org/quizzes/" + privateQuiz + "/questions/new", single("Q " + uniq("x")), 200);
        post(c.token(), "/api/org/quizzes/" + privateQuiz + "/publish", null, 200);
        long fromSuspended = publishedPublic(c2.token(), "Pin suspended " + uniq("f"));
        String url = "/api/admin/featured-quizzes";

        // who may: the platform admin only
        put(c.token(), url, Map.of("quizIds", List.of(pinA)), 403);
        put(null, url, Map.of("quizIds", List.of(pinA)), 401);
        get(c.token(), url, 403);

        // only eligible quizzes, no repeats, at most 12; every problem is reported at once
        JsonNode bad = put(adminToken, url, Map.of("quizIds", List.of(draft, privateQuiz, pinA, pinA, 987654321L)), 400);
        assertThat(code(bad)).isEqualTo("VALIDATION_FAILED");
        assertThat(bad.at("/error/fields/quizIds[0]").isTextual()).isTrue();
        assertThat(bad.at("/error/fields/quizIds[1]").isTextual()).isTrue();
        assertThat(bad.at("/error/fields/quizIds[3]").asText()).contains("twice");
        assertThat(bad.at("/error/fields/quizIds[4]").isTextual()).isTrue();
        List<Long> thirteen = new ArrayList<>();
        for (int i = 0; i < 13; i++) thirteen.add(pinA + 1000L + i);
        assertThat(put(adminToken, url, Map.of("quizIds", thirteen), 400).at("/error/fields/quizIds").asText()).contains("12");
        assertThat(count("select count(*) from quizzes where featured_rank is not null")).isZero();

        // pin, in order; the home row follows at once and in that order
        JsonNode pinned = put(adminToken, url, Map.of("quizIds", List.of(pinB, pinA, fromSuspended)), 200);
        assertThat(pinned.get("max").asInt()).isEqualTo(12);
        assertThat(ids(pinned.get("items"))).containsExactly(pinB, pinA, fromSuspended);
        assertThat(pinned.at("/items/0/featuredRank").asInt()).isEqualTo(1);
        assertThat(ids(get(adminToken, url, 200).get("items"))).containsExactly(pinB, pinA, fromSuspended);
        assertThat(ids(get(null, "/api/public/home/quizzes", 200).get("featured"))).containsExactly(pinB, pinA, fromSuspended);

        // reorder = the same call; both changes are audited
        put(adminToken, url, Map.of("quizIds", List.of(pinA, pinB, fromSuspended)), 200);
        assertThat(count("select count(*) from audit_log where action = 'QUIZ_FEATURED_CHANGED' and target_type = 'QUIZ_FEATURED'")).isGreaterThanOrEqualTo(2);
        assertThat(ids(get(null, "/api/public/home/quizzes", 200).get("featured"))).containsExactly(pinA, pinB, fromSuspended);

        // candidates: public, not pinned yet, searchable, cursor-paged, admin only
        assertThat(ids(get(adminToken, url + "/candidates?q=" + enc(pinCTitle) + "&limit=10", 200).get("items"))).containsExactly(pinC);
        List<Long> candidates = ids(get(adminToken, url + "/candidates?limit=100", 200).get("items"));
        assertThat(candidates).contains(pinC).doesNotContain(pinA, pinB, draft, privateQuiz);
        JsonNode page = get(adminToken, url + "/candidates?limit=1", 200);
        assertThat(page.get("items")).hasSize(1);
        assertThat(page.get("nextCursor").isNull()).isFalse();
        get(c.token(), url + "/candidates", 403);

        // unpublish unpins (and audits), archive unpins, the home row loses them without any manual step
        post(c.token(), "/api/org/quizzes/" + pinA + "/unpublish", null, 200);
        assertThat(jdbc.queryForObject("select featured_rank from quizzes where quiz_id = ?", Integer.class, pinA)).isNull();
        assertThat(count("select count(*) from audit_log where action = 'QUIZ_FEATURED_CHANGED' and target_type = 'QUIZ' and target_id = ?", pinA)).isEqualTo(1);
        assertThat(ids(get(null, "/api/public/home/quizzes", 200).get("featured"))).containsExactly(pinB, fromSuspended);
        post(c.token(), "/api/org/quizzes/" + pinB + "/archive", null, 200);
        assertThat(jdbc.queryForObject("select featured_rank from quizzes where quiz_id = ?", Integer.class, pinB)).isNull();

        // a suspended owner's pins go; reactivating does not bring them back
        post(adminToken, "/api/admin/creators/" + c2.orgId() + "/suspend", Map.of("reason", "test"), 200);
        assertThat(jdbc.queryForObject("select featured_rank from quizzes where quiz_id = ?", Integer.class, fromSuspended)).isNull();
        assertThat(ids(get(null, "/api/public/home/quizzes", 200).get("featured"))).doesNotContain(fromSuspended);
        assertThat(ids(get(adminToken, url + "/candidates?limit=100", 200).get("items"))).doesNotContain(fromSuspended);
        post(adminToken, "/api/admin/creators/" + c2.orgId() + "/reactivate", null, 200);
        assertThat(jdbc.queryForObject("select featured_rank from quizzes where quiz_id = ?", Integer.class, fromSuspended)).isNull();

        // a pinned quiz that stops being public is unpinned too
        put(adminToken, url, Map.of("quizIds", List.of(pinC)), 200);
        Map<String, Object> edit = quizBody("Pin C " + uniq("f"));
        edit.put("visibility", "PRIVATE");
        put(c.token(), "/api/org/quizzes/" + pinC, edit, 200);
        assertThat(jdbc.queryForObject("select featured_rank from quizzes where quiz_id = ?", Integer.class, pinC)).isNull();
        assertThat(get(adminToken, url, 200).get("items")).isEmpty();
    }

    // ------------------------------------------------------------------ 6. taking a public quiz

    @Test
    void anySignedInPersonTakesAFreePublicQuizButAPaidOneIsPaymentRequired() throws Exception {
        Creator c = newCreator();
        Person user = registerUser(), second = registerUser();
        long free = publishedPublic(c.token(), "Take me " + uniq("t"));
        String slug = publicSlug(free);
        String questions = "/api/question/?quizId=" + free, submit = "/api/quizResult/submit?quizId=" + free;

        // anonymous may read the page but not start; status needs a login
        get(null, "/api/public/quizzes/" + slug, 200);
        get(null, questions, 401);
        get(null, "/api/me/quizzes/" + slug + "/status", 401);
        JsonNode before = get(user.token(), "/api/me/quizzes/" + slug + "/status", 200);
        assertThat(before.get("canStart").asBoolean()).isTrue();
        assertThat(before.get("attemptsUsed").asLong()).isZero();
        assertThat(before.get("quizId").asLong()).isEqualTo(free);

        // no assignment, no membership: a plain user takes it
        assertThat(get(user.token(), questions, 200)).hasSize(1);
        post(user.token(), submit, Map.of(), 200);
        assertThat(jdbc.queryForObject("select attempted_at from quiz_results where quiz_quiz_id = ? and user_id = ?", Timestamp.class, free, userId(user)))
                .as("attempted_at is written on submit").isAfter(Timestamp.from(Instant.now().minus(Duration.ofMinutes(1))));
        assertThat(get(user.token(), "/api/me/quizzes/" + slug + "/status", 200).get("attemptsUsed").asLong()).isEqualTo(1);
        // another user's attempts are theirs alone
        assertThat(get(second.token(), "/api/me/quizzes/" + slug + "/status", 200).get("attemptsUsed").asLong()).isZero();
        get(user.token(), "/api/me/quizzes/no-such-" + uniq("u") + "/status", 404);

        // paid: seen, but not startable until Phase 11
        long paid = publishedPublic(c.token(), "Pay me " + uniq("p"), Map.of("pricePaise", 4900));
        String paidSlug = publicSlug(paid);
        JsonNode detail = get(null, "/api/public/quizzes/" + paidSlug, 200);
        assertThat(detail.get("free").asBoolean()).isFalse();
        assertThat(detail.get("pricePaise").asLong()).isEqualTo(4900);
        assertThat(code(get(user.token(), "/api/question/?quizId=" + paid, 409))).isEqualTo("PAYMENT_REQUIRED");
        assertThat(code(post(user.token(), "/api/quizResult/submit?quizId=" + paid, Map.of(), 409))).isEqualTo("PAYMENT_REQUIRED");
        JsonNode paidStatus = get(user.token(), "/api/me/quizzes/" + paidSlug + "/status", 200);
        assertThat(paidStatus.get("canStart").asBoolean()).isFalse();
        assertThat(paidStatus.get("blockedReason").asText()).isEqualTo("PAYMENT_REQUIRED");
        assertThat(count("select count(*) from quiz_results where quiz_quiz_id = ?", paid)).isZero();
        assertThat(get(c.token(), "/api/question/?quizId=" + paid, 200)).hasSize(1); // the owner can still preview
        // the old lists keep hiding it
        List<Long> listed = new ArrayList<>();
        get(user.token(), "/api/quiz/", 200).forEach(n -> listed.add(n.get("quizId").asLong()));
        assertThat(listed).doesNotContain(paid);
    }

    @Test
    void theWindowTheAttemptLimitAndTheExamEngineStillApplyToPublicQuizzes() throws Exception {
        Creator c = newCreator();
        Person user = registerUser();

        long windowed = publishedPublic(c.token(), "Windowed " + uniq("w"));
        String ws = publicSlug(windowed);
        window(windowed, Instant.now().plus(Duration.ofHours(1)), Instant.now().plus(Duration.ofHours(2)));
        JsonNode upcoming = get(user.token(), "/api/me/quizzes/" + ws + "/status", 200);
        assertThat(upcoming.get("canStart").asBoolean()).isFalse();
        assertThat(upcoming.get("blockedReason").asText()).isEqualTo("WINDOW");
        assertThat(upcoming.get("windowState").asText()).isEqualTo("UPCOMING");
        assertThat(get(null, "/api/public/quizzes/" + ws, 200).at("/window/state").asText()).isEqualTo("UPCOMING");
        assertThat(code(get(user.token(), "/api/question/?quizId=" + windowed, 409))).isEqualTo("EXAM_NOT_OPEN");
        window(windowed, Instant.now().minus(Duration.ofHours(3)), Instant.now().minus(Duration.ofHours(2)));
        assertThat(get(user.token(), "/api/me/quizzes/" + ws + "/status", 200).get("windowState").asText()).isEqualTo("CLOSED");
        assertThat(get(null, "/api/public/quizzes/" + ws, 200).at("/window/state").asText()).isEqualTo("CLOSED");
        assertThat(code(get(user.token(), "/api/question/?quizId=" + windowed, 409))).isEqualTo("EXAM_CLOSED");
        window(windowed, null, null);
        assertThat(get(user.token(), "/api/me/quizzes/" + ws + "/status", 200).get("canStart").asBoolean()).isTrue();

        long limited = draftPublic(c.token(), "Limited " + uniq("l"), Map.of("maxAttempts", 1));
        post(c.token(), "/api/org/quizzes/" + limited + "/publish", null, 200);
        String ls = publicSlug(limited);
        post(user.token(), "/api/quizResult/submit?quizId=" + limited, Map.of(), 200);
        JsonNode used = get(user.token(), "/api/me/quizzes/" + ls + "/status", 200);
        assertThat(used.get("blockedReason").asText()).isEqualTo("ATTEMPTS");
        assertThat(used.get("attemptsUsed").asLong()).isEqualTo(1);
        assertThat(used.get("maxAttempts").asInt()).isEqualTo(1);
        assertThat(code(post(user.token(), "/api/quizResult/submit?quizId=" + limited, Map.of(), 409))).isEqualTo("ATTEMPTS_EXHAUSTED");

        long engine = draftPublic(c.token(), "Engine " + uniq("e"));
        post(c.token(), "/api/org/quizzes/" + engine + "/questions/new", Map.of("type", "MULTIPLE_CHOICE", "content", "Pick all " + uniq("x"), "options", List.of(
                Map.of("text", "A", "correct", true), Map.of("text", "B", "correct", true), Map.of("text", "C", "correct", false))), 200);
        post(c.token(), "/api/org/quizzes/" + engine + "/publish", null, 200);
        JsonNode engineStatus = get(user.token(), "/api/me/quizzes/" + publicSlug(engine) + "/status", 200);
        assertThat(engineStatus.get("canStart").asBoolean()).isTrue(); // the exam engine takes every question type
        assertThat(engineStatus.get("blockedReason").isNull()).isTrue();
        assertThat(engineStatus.get("inProgressAttemptId").isNull()).isTrue();
        assertThat(get(null, "/api/public/quizzes/" + publicSlug(engine), 200).get("requiresExamEngine").asBoolean()).isTrue();
        assertThat(code(post(user.token(), "/api/quizResult/submit?quizId=" + engine, Map.of(), 409))).isEqualTo("REQUIRES_EXAM_ENGINE");
    }

    @Test
    void aSuspendedOwnersPublicQuizCannotBeTakenEither() throws Exception {
        Creator c = newCreator();
        Person user = registerUser();
        long quiz = publishedPublic(c.token(), "Owner away " + uniq("s"));
        String slug = publicSlug(quiz);
        get(user.token(), "/api/question/?quizId=" + quiz, 200);
        post(adminToken, "/api/admin/creators/" + c.orgId() + "/suspend", Map.of("reason", "test"), 200);
        get(user.token(), "/api/question/?quizId=" + quiz, 404);
        post(user.token(), "/api/quizResult/submit?quizId=" + quiz, Map.of(), 404);
        get(user.token(), "/api/me/quizzes/" + slug + "/status", 404);
        post(adminToken, "/api/admin/creators/" + c.orgId() + "/reactivate", null, 200);
        get(user.token(), "/api/question/?quizId=" + quiz, 200);
    }

    // ------------------------------------------------------------------ 7. meta pages, sitemap, robots

    @Test
    void metaPagesAreServerRenderedAndEscaped() throws Exception {
        Creator c = newCreator();
        String hostile = "<script>alert(1)</script> Quiz & \"More\" " + uniq("m");
        long id = publishedPublic(c.token(), hostile, Map.of("description", "Desc <b>bold</b> & more"));
        String slug = publicSlug(id);

        MockHttpServletResponse res = raw(HttpMethod.GET, "/quiz/" + slug);
        String html = text(res);
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentType()).startsWith("text/html");
        assertThat(html).contains("<div id=\"root\"></div>").doesNotContain("Old description").doesNotContain("<title>Quiz Master</title>");
        assertThat(html).contains("<title>&lt;script&gt;alert(1)&lt;/script&gt; Quiz &amp; &quot;More&quot; ");
        assertThat(html).contains("property=\"og:title\"").contains("property=\"og:description\"").contains("property=\"og:image\" content=\"https://quiz.example/logo512.png\"")
                .contains("property=\"og:url\" content=\"https://quiz.example/quiz/" + slug + "\"")
                .contains("<link rel=\"canonical\" href=\"https://quiz.example/quiz/" + slug + "\" />")
                .contains("name=\"twitter:card\"").contains("Desc &lt;b&gt;bold&lt;/b&gt; &amp; more");
        assertThat(html).doesNotContain("<script>alert(1)").doesNotContain("<b>bold</b>");
        // JSON-LD is valid JSON that cannot close its script tag
        Matcher m = Pattern.compile("<script type=\"application/ld\\+json\">(.*?)</script>", Pattern.DOTALL).matcher(html);
        assertThat(m.find()).isTrue();
        assertThat(m.group(1)).doesNotContain("<");
        JsonNode ld = json.readTree(m.group(1));
        assertThat(ld.get("@type").asText()).isEqualTo("Quiz");
        assertThat(ld.get("name").asText()).isEqualTo(hostile);
        assertThat(ld.get("isAccessibleForFree").asBoolean()).isTrue();
        assertThat(ld.at("/author/name").asText()).startsWith("Creator ");
        assertThat(raw(HttpMethod.HEAD, "/quiz/" + slug).getStatus()).isEqualTo(200);

        // a draft, an unknown link and a bad one: the same 404 page with noindex
        long draft = draftPublic(c.token(), "Meta draft " + uniq("d"));
        jdbc.update("update quizzes set public_slug = ? where quiz_id = ?", "meta-draft-" + uniq("h"), draft);
        String unknownHtml = text(raw(HttpMethod.GET, "/quiz/no-such-" + uniq("u")));
        MockHttpServletResponse hidden = raw(HttpMethod.GET, "/quiz/" + publicSlug(draft));
        assertThat(hidden.getStatus()).isEqualTo(404);
        assertThat(text(hidden)).isEqualTo(unknownHtml).contains("name=\"robots\" content=\"noindex\"").contains("<div id=\"root\"></div>");
        assertThat(raw(HttpMethod.GET, "/quiz/%3Cb%3E").getStatus()).isEqualTo(404);

        // creator page and explore
        MockHttpServletResponse creator = raw(HttpMethod.GET, "/creator/" + c.slug());
        assertThat(creator.getStatus()).isEqualTo(200);
        assertThat(text(creator)).contains("<title>Creator ").contains("property=\"og:url\" content=\"https://quiz.example/creator/" + c.slug() + "\"").contains("\"@type\":\"Person\"");
        assertThat(raw(HttpMethod.GET, "/creator/nobody-" + run).getStatus()).isEqualTo(404);
        MockHttpServletResponse explore = raw(HttpMethod.GET, "/explore");
        assertThat(explore.getStatus()).isEqualTo(200);
        assertThat(text(explore)).contains("<title>Explore quizzes | Quiz Master</title>");
        post(adminToken, "/api/admin/creators/" + c.orgId() + "/suspend", Map.of("reason", "test"), 200);
        assertThat(raw(HttpMethod.GET, "/creator/" + c.slug()).getStatus()).isEqualTo(404);
        assertThat(raw(HttpMethod.GET, "/quiz/" + slug).getStatus()).isEqualTo(404);
        post(adminToken, "/api/admin/creators/" + c.orgId() + "/reactivate", null, 200);
    }

    @Test
    void withoutTheWebAppsIndexFileAMinimalPageWithTheSameTagsIsServed() throws Exception {
        Creator c = newCreator();
        long id = publishedPublic(c.token(), "Minimal page " + uniq("m"));
        String slug = publicSlug(id);
        Files.delete(INDEX);
        try {
            MockHttpServletResponse res = raw(HttpMethod.GET, "/quiz/" + slug);
            String html = text(res);
            assertThat(res.getStatus()).isEqualTo(200);
            assertThat(html).contains("<title>Minimal page ").contains("property=\"og:title\"")
                    .contains("location.origin !== \"https://quiz.example\"").contains("location.replace(\"https://quiz.example/quiz/" + slug + "\")");
        } finally {
            writeIndex();
        }
    }

    @Test
    void theSitemapListsOnlyPublicItemsWithDatesAndRobotsPointsToIt() throws Exception {
        Creator c = newCreator(), gone = newCreator();
        long visible = publishedPublic(c.token(), "Mapped " + uniq("m"));
        long draft = draftPublic(c.token(), "Mapped draft " + uniq("d"));
        long archived = publishedPublic(c.token(), "Mapped archived " + uniq("a"));
        post(c.token(), "/api/org/quizzes/" + archived + "/archive", null, 200);
        long suspended = publishedPublic(gone.token(), "Mapped suspended " + uniq("s"));
        Map<String, Object> priv = quizBody("Mapped private " + uniq("p"));
        priv.put("visibility", "PRIVATE");
        long privateQuiz = post(c.token(), "/api/org/quizzes", priv, 200).get("id").asLong();
        post(c.token(), "/api/org/quizzes/" + privateQuiz + "/questions/new", single("Q " + uniq("x")), 200);
        post(c.token(), "/api/org/quizzes/" + privateQuiz + "/publish", null, 200);
        // links set by hand on a draft and a private quiz must not leak either
        jdbc.update("update quizzes set public_slug = ? where quiz_id = ?", "sneaky-private-" + uniq("s"), privateQuiz);
        jdbc.update("update quizzes set public_slug = ? where quiz_id = ?", "sneaky-draft-" + uniq("s"), draft);
        post(adminToken, "/api/admin/creators/" + gone.orgId() + "/suspend", Map.of("reason", "test"), 200);
        try {
            MockHttpServletResponse res = raw(HttpMethod.GET, "/sitemap.xml");
            String xml = text(res);
            assertThat(res.getStatus()).isEqualTo(200);
            assertThat(res.getContentType()).contains("xml");
            assertThat(xml).contains("<loc>https://quiz.example/quiz/" + publicSlug(visible) + "</loc>")
                    .contains("<loc>https://quiz.example/creator/" + c.slug() + "</loc>")
                    .contains("<loc>https://quiz.example/</loc>").contains("<loc>https://quiz.example/explore</loc>").contains("<loc>https://quiz.example/about</loc>");
            for (long hiddenId : List.of(draft, archived, suspended, privateQuiz)) {
                String s = publicSlug(hiddenId);
                assertThat(xml).as("quiz %d", hiddenId).doesNotContain("/quiz/" + s + "<");
            }
            assertThat(xml).doesNotContain("/creator/" + gone.slug() + "<");
            // well-formed XML and every date is YYYY-MM-DD (today for a quiz that was just published)
            javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new java.io.ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            Matcher dates = Pattern.compile("<lastmod>(.*?)</lastmod>").matcher(xml);
            int n = 0;
            while (dates.find()) {
                assertThat(dates.group(1)).matches("\\d{4}-\\d{2}-\\d{2}");
                n++;
            }
            assertThat(n).isGreaterThanOrEqualTo(2);
            assertThat(xml).contains("/quiz/" + publicSlug(visible) + "</loc><lastmod>" + LocalDate.now(ZoneOffset.UTC) + "</lastmod>");
        } finally {
            post(adminToken, "/api/admin/creators/" + gone.orgId() + "/reactivate", null, 200);
        }

        MockHttpServletResponse robots = raw(HttpMethod.GET, "/robots.txt");
        assertThat(robots.getStatus()).isEqualTo(200);
        assertThat(robots.getContentType()).startsWith("text/plain");
        assertThat(text(robots)).contains("User-agent: *").contains("Disallow: /api/").contains("Disallow: /admin").contains("Disallow: /college")
                .contains("Disallow: /manage").contains("Sitemap: https://quiz.example/sitemap.xml");
    }

    @Test
    void publicEndpointsNeedNoLoginAndPrivateOnesStillDo() throws Exception {
        get(null, "/api/public/quizzes", 200);
        get(null, "/api/public/home/quizzes", 200);
        assertThat(raw(HttpMethod.GET, "/explore").getStatus()).isEqualTo(200);
        get(null, "/api/admin/featured-quizzes", 401);
        get(null, "/api/me/quizzes/anything/status", 401);
        get(null, "/api/org/quizzes/public-slug-available?slug=abc", 401);
        assertThat(raw(HttpMethod.POST, "/quiz/abc").getStatus()).isIn(401, 403, 405);
    }
}
