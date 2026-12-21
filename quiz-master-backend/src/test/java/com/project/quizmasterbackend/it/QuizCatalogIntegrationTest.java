package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 6 (piece 6b) end to end on the real PostgreSQL schema "it_test" with real JWTs: the subject tree, the question bank
 * (college shared, creator private, other college 404), quizzes and their questions, the platform admin's read-only list,
 * CSV import and export, and the old catalogue endpoints. Every name carries a per-run suffix, so reruns never collide.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username=",
        "app.public-base-url=https://quiz.example"
})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class QuizCatalogIntegrationTest {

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

    record Person(String username, String token) {}
    record College(long id, Person admin) {}
    /** A registered person who became a creator; the token is inside the creator workspace. */
    record Creator(long orgId, String token) {}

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
        MockHttpServletRequestBuilder b = request(method, url);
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

    JsonNode login(String identifier, String password) throws Exception {
        return post(null, "/api/login", Map.of("username", identifier, "password", password), 200);
    }

    String code(JsonNode body) {
        return body.path("error").path("code").asText();
    }

    int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    int audit(String action, Long orgId) {
        return count("select count(*) from audit_log where action = ? and organisation_id = ?", action, orgId);
    }

    College newCollege() throws Exception {
        String user = uniq("cadm");
        JsonNode created = post(adminToken, "/api/admin/organisations", Map.of("name", "Quiz College " + uniq("n"),
                "contactEmail", "c@example.test", "contactPhone", "0123456789", "address", "Main road",
                "collegeAdmin", Map.of("firstName", "Cora", "lastName", "Admin", "email", user + "@example.test", "username", user)), 200);
        String temp = created.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return new College(created.at("/organisation/id").asLong(), new Person(user, login(user, PW).get("jwtToken").asText()));
    }

    Person member(College c, String role) throws Exception {
        long dept = post(c.admin().token(), "/api/org/departments", Map.of("name", "Dept " + uniq("d")), 200).get("id").asLong();
        String user = uniq(role.toLowerCase().substring(0, 3));
        Map<String, Object> body = new HashMap<>(Map.of("firstName", "Mem", "lastName", "Ber", "email", user + "@example.test",
                "username", user, "role", role, "departmentIds", List.of(dept)));
        if (role.equals("STUDENT")) body.put("registrationNo", "R" + uniq("r"));
        JsonNode r = post(c.admin().token(), "/api/org/members", body, 200);
        String temp = r.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return new Person(user, login(user, PW).get("jwtToken").asText());
    }

    Creator newCreator() throws Exception {
        String user = uniq("cre");
        post(null, "/api/register", Map.of("firstName", "Cre", "lastName", "Ator", "username", user, "password", PW, "email", user + "@example.test"), 200);
        String t = login(user, PW).get("jwtToken").asText();
        JsonNode r = post(t, "/api/me/creator", Map.of("displayName", "Creator " + user, "slug", "q-" + run + seq.incrementAndGet()), 200);
        return new Creator(r.get("organisationId").asLong(), r.get("jwtToken").asText());
    }

    Person registerUser() throws Exception {
        String user = uniq("stu");
        post(null, "/api/register", Map.of("firstName", "Stu", "lastName", "Dent", "username", user, "password", PW, "email", user + "@example.test"), 200);
        return new Person(user, login(user, PW).get("jwtToken").asText());
    }

    Map<String, Object> single(String text) {
        return Map.of("type", "SINGLE_CHOICE", "content", text, "options", List.of(
                Map.of("text", "Alpha", "correct", false), Map.of("text", "Beta", "correct", true), Map.of("text", "Gamma", "correct", false)));
    }

    long newQuestion(String token, String text) throws Exception {
        return post(token, "/api/org/questions", single(text), 200).get("id").asLong();
    }

    Map<String, Object> quizBody(String title) {
        return new HashMap<>(Map.of("title", title, "description", "About " + title, "durationMinutes", 20));
    }

    long newQuiz(String token, String title) throws Exception {
        return post(token, "/api/org/quizzes", quizBody(title), 200).get("id").asLong();
    }

    List<Long> ids(JsonNode page) {
        List<Long> out = new ArrayList<>();
        page.get("items").forEach(i -> out.add(i.get("id").asLong()));
        return out;
    }

    // ------------------------------------------------------------------ 1. the subject tree

    @Test
    void subjectTreeIsAdminManagedTwoLevelsAndLegacyCategoriesStayTopLevel() throws Exception {
        String title = uniq("Physics");
        JsonNode subject = post(adminToken, "/api/admin/categories", Map.of("title", title, "description", "Physics"), 200);
        long subjectId = subject.get("id").asLong();
        assertThat(subject.get("slug").asText()).startsWith("physics");
        JsonNode sub = post(adminToken, "/api/admin/categories", Map.of("title", "Optics", "parentId", subjectId), 200);
        long subId = sub.get("id").asLong();

        // two levels at most; slug unique among siblings
        assertThat(code(post(adminToken, "/api/admin/categories", Map.of("title", "Deep", "parentId", subId), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(post(adminToken, "/api/admin/categories", Map.of("title", "Optics 2", "parentId", subjectId, "slug", sub.get("slug").asText()), 409))).isEqualTo("SLUG_TAKEN");
        post(adminToken, "/api/admin/categories", Map.of("title", "Optics", "parentId", subjectId), 200); // same title: slug gets -2

        // everybody logged in reads the active tree; only the admin edits it
        College college = newCollege();
        JsonNode tree = get(college.admin().token(), "/api/categories/tree", 200);
        JsonNode node = null;
        for (JsonNode n : tree) if (n.get("id").asLong() == subjectId) node = n;
        assertThat(node).isNotNull();
        assertThat(node.get("children")).hasSize(2);
        get(null, "/api/categories/tree", 200); // public since Phase 7: logged-out visitors filter Explore by subject
        post(college.admin().token(), "/api/admin/categories", Map.of("title", "Nope"), 403);

        // the old endpoint lists top-level subjects only
        JsonNode legacy = get(adminToken, "/api/category/", 200);
        List<Long> legacyIds = new ArrayList<>();
        legacy.forEach(c -> legacyIds.add(c.get("catId").asLong()));
        assertThat(legacyIds).contains(subjectId).doesNotContain(subId);
        assertThat(legacy.get(0).fieldNames()).toIterable().containsExactlyInAnyOrder("catId", "title", "description");

        // archive hides the subject and its subcategories from the tree; restore needs an active parent
        post(adminToken, "/api/admin/categories/" + subjectId + "/archive", null, 200);
        for (JsonNode n : get(college.admin().token(), "/api/categories/tree", 200)) assertThat(n.get("id").asLong()).isNotEqualTo(subjectId);
        assertThat(code(post(adminToken, "/api/admin/categories/" + subId + "/restore", null, 409))).isEqualTo("PARENT_ARCHIVED");
        post(adminToken, "/api/admin/categories/" + subjectId + "/restore", null, 200);
        assertThat(audit("CATEGORY_CREATED", jdbc.queryForObject("select id from organisation where type = 'PLATFORM'", Long.class))).isGreaterThanOrEqualTo(3);
    }

    // ------------------------------------------------------------------ 2. question bank visibility

    @Test
    void collegeBankIsSharedCreatorBankIsPrivateAndOtherCollegesAre404() throws Exception {
        College a = newCollege(), b = newCollege();
        Person t1 = member(a, "TEACHER"), t2 = member(a, "TEACHER"), student = member(a, "STUDENT");
        Creator creator = newCreator();

        long q1 = newQuestion(t1.token(), "Teacher one question " + uniq("x"));
        long qAdmin = newQuestion(a.admin().token(), "Admin question " + uniq("x"));
        long qCreator = newQuestion(creator.token(), "Creator question " + uniq("x"));
        long qOther = newQuestion(b.admin().token(), "Other college question " + uniq("x"));

        // college: every teacher and the admin see all active questions of the college, nobody else's
        for (String tok : List.of(t1.token(), t2.token(), a.admin().token())) {
            List<Long> seen = ids(get(tok, "/api/org/questions?limit=100", 200));
            assertThat(seen).contains(q1, qAdmin).doesNotContain(qCreator, qOther);
        }
        assertThat(ids(get(t1.token(), "/api/org/questions?mine=true", 200))).containsExactly(q1);
        // creator: only their own; the platform admin has a bank of their own
        assertThat(ids(get(creator.token(), "/api/org/questions", 200))).containsExactly(qCreator);
        assertThat(ids(get(adminToken, "/api/org/questions?limit=100", 200))).doesNotContain(q1, qAdmin, qCreator, qOther);

        // another college: 404 on read, edit, archive, duplicate
        get(b.admin().token(), "/api/org/questions/" + q1, 404);
        put(b.admin().token(), "/api/org/questions/" + q1, single("hijack"), 404);
        post(b.admin().token(), "/api/org/questions/" + q1 + "/archive", null, 404);
        post(b.admin().token(), "/api/org/questions/" + q1 + "/duplicate", null, 404);
        get(creator.token(), "/api/org/questions/" + q1, 404);
        get(a.admin().token(), "/api/org/questions/" + qCreator, 404);

        // roles: a student has no access at all
        get(student.token(), "/api/org/questions", 403);
        post(student.token(), "/api/org/questions", single("no"), 403);
        get(null, "/api/org/questions", 401);

        // a teacher edits only their own question; the college admin edits any question of the college
        put(t2.token(), "/api/org/questions/" + q1, single("Colleague edit"), 403);
        put(t1.token(), "/api/org/questions/" + q1, single("Own edit"), 200);
        JsonNode edited = put(a.admin().token(), "/api/org/questions/" + q1, single("Admin edit"), 200);
        assertThat(edited.get("content").asText()).isEqualTo("Admin edit");
        post(t2.token(), "/api/org/questions/" + q1 + "/archive", null, 403);

        // a teacher duplicates a colleague's question to get one of their own
        JsonNode copy = post(t2.token(), "/api/org/questions/" + q1 + "/duplicate", null, 200);
        assertThat(copy.get("id").asLong()).isNotEqualTo(q1);
        assertThat(copy.get("editable").asBoolean()).isTrue();
        assertThat(copy.get("options")).hasSize(3);

        // archive hides it from the default list but keeps it under status=ARCHIVED
        post(t1.token(), "/api/org/questions/" + qAdmin + "/archive", null, 403);
        post(a.admin().token(), "/api/org/questions/" + qAdmin + "/archive", null, 200);
        assertThat(ids(get(t1.token(), "/api/org/questions?limit=100", 200))).doesNotContain(qAdmin);
        assertThat(ids(get(t1.token(), "/api/org/questions?status=ARCHIVED&limit=100", 200))).contains(qAdmin);
        assertThat(code(put(a.admin().token(), "/api/org/questions/" + qAdmin, single("x"), 409))).isEqualTo("QUESTION_ARCHIVED");

        assertThat(audit("QUESTION_CREATED", a.id())).isGreaterThanOrEqualTo(3);
        assertThat(audit("QUESTION_UPDATED", a.id())).isEqualTo(2);
        assertThat(audit("QUESTION_ARCHIVED", a.id())).isEqualTo(1);
    }

    @Test
    void questionsOfAllFiveTypesAreValidatedAndListsUseCursors() throws Exception {
        College c = newCollege();
        String tok = c.admin().token();
        List<Map<String, Object>> valid = List.of(
                single("Single"),
                Map.of("type", "MULTIPLE_CHOICE", "content", "Multi", "options", List.of(Map.of("text", "A", "correct", true), Map.of("text", "B", "correct", true), Map.of("text", "C", "correct", false))),
                Map.of("type", "TRUE_FALSE", "content", "TF", "options", List.of(Map.of("text", "true", "correct", false), Map.of("text", "False", "correct", true))),
                Map.of("type", "SHORT_ANSWER", "content", "Short", "acceptedAnswers", List.of(Map.of("answer", "Paris", "caseSensitive", false), Map.of("answer", "paris", "caseSensitive", true))),
                Map.of("type", "DESCRIPTIVE", "content", "Essay", "marks", 10));
        for (Map<String, Object> q : valid) {
            JsonNode v = post(tok, "/api/org/questions", q, 200);
            assertThat(v.get("type").asText()).isEqualTo(q.get("type"));
        }
        JsonNode tf = get(tok, "/api/org/questions?type=TRUE_FALSE", 200).get("items").get(0);
        assertThat(tf.at("/options/0/text").asText()).isEqualTo("True"); // normalised order and case
        assertThat(tf.at("/options/1/correct").asBoolean()).isTrue();
        assertThat(get(tok, "/api/org/questions?type=SHORT_ANSWER", 200).get("items").get(0).get("acceptedAnswers")).hasSize(2);
        assertThat(get(tok, "/api/org/questions?type=DESCRIPTIVE", 200).get("items").get(0).get("marks").decimalValue()).isEqualByComparingTo("10");
        assertThat(get(tok, "/api/org/questions?type=SINGLE_CHOICE", 200).get("items").get(0).get("marks").decimalValue()).isEqualByComparingTo("5");

        // invalid: every problem is reported with its field path
        JsonNode bad = post(tok, "/api/org/questions", Map.of("type", "SINGLE_CHOICE", "content", " ", "options", List.of(
                Map.of("text", "A", "correct", true), Map.of("text", "A", "correct", true))), 400);
        assertThat(code(bad)).isEqualTo("VALIDATION_FAILED");
        assertThat(bad.at("/error/fields/content").isTextual()).isTrue();
        assertThat(bad.get("error").get("fields").has("options[1].text")).isTrue();
        assertThat(code(post(tok, "/api/org/questions", Map.of("type", "SHORT_ANSWER", "content", "x"), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(post(tok, "/api/org/questions", Map.of("type", "DESCRIPTIVE", "content", "x", "options", List.of(Map.of("text", "a", "correct", true))), 400))).isEqualTo("VALIDATION_FAILED");
        post(tok, "/api/org/questions", Map.of("type", "BOGUS", "content", "x"), 400);
        post(tok, "/api/org/questions", Map.of("type", "DESCRIPTIVE", "content", "x", "marks", 0), 400);
        post(tok, "/api/org/questions", Map.of("type", "DESCRIPTIVE", "content", "x", "imageKey", "someone-elses.png"), 400);
        post(tok, "/api/org/questions", Map.of("type", "DESCRIPTIVE", "content", "x", "categoryId", 987654321L), 400);

        // cursor paging, newest first, no repeats
        JsonNode first = get(tok, "/api/org/questions?limit=2", 200);
        assertThat(first.get("items")).hasSize(2);
        JsonNode second = get(tok, "/api/org/questions?limit=2&cursor=" + first.get("nextCursor").asLong(), 200);
        assertThat(ids(first)).doesNotContainAnyElementsOf(ids(second));
        assertThat(ids(first).get(1)).isGreaterThan(ids(second).get(0));
        get(tok, "/api/org/questions?limit=101", 400);
    }

    // ------------------------------------------------------------------ 3. quizzes

    @Test
    void quizzesAreCreatedAsDraftScopedToTheirOwnerAndEditedByAuthorOrAdmin() throws Exception {
        College a = newCollege(), b = newCollege();
        Person t1 = member(a, "TEACHER"), t2 = member(a, "TEACHER"), student = member(a, "STUDENT");
        Creator creator = newCreator();

        JsonNode created = post(t1.token(), "/api/org/quizzes", quizBody("Algebra " + uniq("q")), 200);
        long quizId = created.get("id").asLong();
        assertThat(created.get("status").asText()).isEqualTo("DRAFT");
        assertThat(created.get("visibility").asText()).isEqualTo("ORGANISATION"); // college default
        assertThat(created.get("ownerOrganisationId").asLong()).isEqualTo(a.id());
        assertThat(created.get("slug").asText()).startsWith("algebra");
        assertThat(created.get("editable").asBoolean()).isTrue();
        assertThat(created.get("questionCount").asInt()).isZero();
        assertThat(count("select is_active::int from quizzes where quiz_id = ?", quizId)).isZero();

        // read: staff of the college see it; other colleges 404; students and anonymous are refused
        assertThat(get(t2.token(), "/api/org/quizzes/" + quizId, 200).get("editable").asBoolean()).isFalse();
        assertThat(ids(get(a.admin().token(), "/api/org/quizzes?limit=100", 200))).contains(quizId);
        assertThat(ids(get(t2.token(), "/api/org/quizzes?mine=true", 200))).doesNotContain(quizId);
        assertThat(ids(get(t1.token(), "/api/org/quizzes?mine=true", 200))).containsExactly(quizId);
        assertThat(ids(get(a.admin().token(), "/api/org/quizzes?status=PUBLISHED", 200))).doesNotContain(quizId);
        assertThat(ids(get(b.admin().token(), "/api/org/quizzes?limit=100", 200))).doesNotContain(quizId);
        get(b.admin().token(), "/api/org/quizzes/" + quizId, 404);
        put(b.admin().token(), "/api/org/quizzes/" + quizId, quizBody("x"), 404);
        post(b.admin().token(), "/api/org/quizzes/" + quizId + "/duplicate", null, 404);
        get(creator.token(), "/api/org/quizzes/" + quizId, 404);
        get(student.token(), "/api/org/quizzes", 403);
        post(student.token(), "/api/org/quizzes", quizBody("no"), 403);
        get(null, "/api/org/quizzes", 401);

        // edit: author and college admin yes, a colleague teacher no
        Map<String, Object> edit = quizBody("Algebra v2 " + uniq("q"));
        edit.put("version", created.get("version").asLong());
        edit.put("difficulty", "HARD");
        edit.put("maxAttempts", 3);
        edit.put("negativeMarking", true);
        put(t2.token(), "/api/org/quizzes/" + quizId, edit, 403);
        JsonNode updated = put(t1.token(), "/api/org/quizzes/" + quizId, edit, 200);
        assertThat(updated.get("difficulty").asText()).isEqualTo("HARD");
        assertThat(updated.get("maxAttempts").asInt()).isEqualTo(3);
        assertThat(updated.get("negativeMarking").asBoolean()).isTrue();
        assertThat(updated.get("version").asLong()).isGreaterThan(created.get("version").asLong());
        // the same stale version again: 409
        assertThat(code(put(t1.token(), "/api/org/quizzes/" + quizId, edit, 409))).isEqualTo("STALE_QUIZ");
        edit.remove("version");
        put(a.admin().token(), "/api/org/quizzes/" + quizId, edit, 200);

        // validation: visibility, price, window, duration, category
        Map<String, Object> bad = quizBody("Bad");
        bad.put("visibility", "PLATFORM_MEMBERS");
        assertThat(post(t1.token(), "/api/org/quizzes", bad, 400).at("/error/fields/visibility").isTextual()).isTrue();
        bad.put("visibility", "PRIVATE");
        bad.put("pricePaise", 500);
        assertThat(post(t1.token(), "/api/org/quizzes", bad, 400).at("/error/fields/pricePaise").isTextual()).isTrue();
        bad.remove("pricePaise");
        bad.put("startsAt", "2027-01-02T10:00:00Z");
        bad.put("endsAt", "2027-01-02T09:00:00Z");
        assertThat(post(t1.token(), "/api/org/quizzes", bad, 400).at("/error/fields/endsAt").isTextual()).isTrue();
        bad.remove("startsAt");
        bad.remove("endsAt");
        bad.put("durationMinutes", 601);
        assertThat(post(t1.token(), "/api/org/quizzes", bad, 400).at("/error/fields/durationMinutes").isTextual()).isTrue();
        bad.put("durationMinutes", 30);
        bad.put("categoryId", 987654321L);
        assertThat(post(t1.token(), "/api/org/quizzes", bad, 400).at("/error/fields/categoryId").isTextual()).isTrue();

        // slug: explicit slug is unique per owner; the same slug in another organisation is fine
        Map<String, Object> withSlug = quizBody("Slugged");
        withSlug.put("slug", "my-" + run);
        post(t1.token(), "/api/org/quizzes", withSlug, 200);
        assertThat(code(post(t1.token(), "/api/org/quizzes", withSlug, 409))).isEqualTo("SLUG_TAKEN");
        post(b.admin().token(), "/api/org/quizzes", withSlug, 200);
        // two quizzes with one title get different slugs
        String same = "Same title " + uniq("s");
        String s1 = post(t1.token(), "/api/org/quizzes", quizBody(same), 200).get("slug").asText();
        String s2 = post(t1.token(), "/api/org/quizzes", quizBody(same), 200).get("slug").asText();
        assertThat(s1).isNotEqualTo(s2);

        // price: a creator may sell, default visibility private; ORGANISATION is not for creators
        Map<String, Object> paid = quizBody("Paid " + uniq("p"));
        paid.put("pricePaise", 4900);
        JsonNode cq = post(creator.token(), "/api/org/quizzes", paid, 200);
        assertThat(cq.get("pricePaise").asLong()).isEqualTo(4900);
        assertThat(cq.get("visibility").asText()).isEqualTo("PRIVATE");
        paid.put("visibility", "ORGANISATION");
        post(creator.token(), "/api/org/quizzes", paid, 400);

        // duplicate: a new draft owned by the caller
        JsonNode dup = post(t2.token(), "/api/org/quizzes/" + quizId + "/duplicate", null, 200);
        assertThat(dup.get("id").asLong()).isNotEqualTo(quizId);
        assertThat(dup.get("status").asText()).isEqualTo("DRAFT");
        assertThat(dup.get("title").asText()).endsWith("(copy)");
        assertThat(dup.get("createdByName").asText()).isNotBlank();

        assertThat(audit("QUIZ_CREATED", a.id())).isGreaterThanOrEqualTo(5);
        assertThat(audit("QUIZ_UPDATED", a.id())).isEqualTo(2);
    }

    @Test
    void quizQuestionsAreChosenFromTheOwnersBankInOrderAndLockedWhilePublished() throws Exception {
        College a = newCollege(), b = newCollege();
        Person t1 = member(a, "TEACHER"), t2 = member(a, "TEACHER");
        long q1 = newQuestion(t1.token(), "First " + uniq("x")), q2 = newQuestion(t2.token(), "Second " + uniq("x")), q3 = newQuestion(a.admin().token(), "Third " + uniq("x"));
        long foreign = newQuestion(b.admin().token(), "Foreign " + uniq("x"));
        long quizId = newQuiz(t1.token(), "Mixed " + uniq("q"));

        // attach in order with a marks override; colleagues' questions in the shared bank are allowed
        JsonNode attached = put(t1.token(), "/api/org/quizzes/" + quizId + "/questions", Map.of("questions", List.of(
                Map.of("questionId", q3), Map.of("questionId", q1, "marksOverride", 2.5), Map.of("questionId", q2))), 200);
        assertThat(attached).hasSize(3);
        assertThat(attached.get(0).get("questionId").asLong()).isEqualTo(q3);
        assertThat(attached.get(1).get("effectiveMarks").decimalValue()).isEqualByComparingTo("2.5");
        assertThat(attached.get(2).get("effectiveMarks").decimalValue()).isEqualByComparingTo("5");
        assertThat(attached.get(0).at("/question/options")).hasSize(3);
        JsonNode view = get(t1.token(), "/api/org/quizzes/" + quizId, 200);
        assertThat(view.get("questionCount").asInt()).isEqualTo(3);
        assertThat(view.get("totalMarks").decimalValue()).isEqualByComparingTo("12.5");

        // reorder and remove
        JsonNode reordered = put(t1.token(), "/api/org/quizzes/" + quizId + "/questions", Map.of("questions", List.of(
                Map.of("questionId", q2), Map.of("questionId", q3))), 200);
        assertThat(reordered).hasSize(2);
        assertThat(reordered.get(0).get("questionId").asLong()).isEqualTo(q2);
        assertThat(get(t1.token(), "/api/org/quizzes/" + quizId + "/questions", 200)).hasSize(2);
        assertThat(count("select count(*) from quiz_question where quiz_id = ?", quizId)).isEqualTo(2);

        // rules: another organisation's question is a 404, duplicates and bad marks are 400, a colleague cannot change my quiz
        put(t1.token(), "/api/org/quizzes/" + quizId + "/questions", Map.of("questions", List.of(Map.of("questionId", foreign))), 404);
        assertThat(put(t1.token(), "/api/org/quizzes/" + quizId + "/questions", Map.of("questions", List.of(Map.of("questionId", q1), Map.of("questionId", q1))), 400)
                .get("error").get("fields").has("questions[1].questionId")).isTrue();
        put(t1.token(), "/api/org/quizzes/" + quizId + "/questions", Map.of("questions", List.of(Map.of("questionId", q1, "marksOverride", 0))), 400);
        put(t2.token(), "/api/org/quizzes/" + quizId + "/questions", Map.of("questions", List.of(Map.of("questionId", q1))), 403);
        put(b.admin().token(), "/api/org/quizzes/" + quizId + "/questions", Map.of("questions", List.of()), 404);
        get(b.admin().token(), "/api/org/quizzes/" + quizId + "/questions", 404);

        // pass marks cannot exceed the total marks (10 after the reorder)
        Map<String, Object> edit = quizBody("Mixed again");
        edit.put("passMarks", 11);
        assertThat(put(t1.token(), "/api/org/quizzes/" + quizId, edit, 400).at("/error/fields/passMarks").isTextual()).isTrue();
        edit.put("passMarks", 10);
        put(t1.token(), "/api/org/quizzes/" + quizId, edit, 200);

        // create a question inside the quiz in one step
        JsonNode added = post(t1.token(), "/api/org/quizzes/" + quizId + "/questions/new", single("Brand new " + uniq("x")), 200);
        assertThat(added.get("position").asInt()).isEqualTo(3);
        assertThat(get(t2.token(), "/api/org/questions/" + added.get("questionId").asLong(), 200).get("quizCount").asInt()).isEqualTo(1);

        // a published quiz is locked: questions and marks (409), and its questions cannot be edited or archived
        jdbc.update("update quizzes set status = 'PUBLISHED', is_active = true where quiz_id = ?", quizId);
        assertThat(code(put(t1.token(), "/api/org/quizzes/" + quizId + "/questions", Map.of("questions", List.of(Map.of("questionId", q1))), 409))).isEqualTo("QUIZ_PUBLISHED");
        assertThat(code(post(t1.token(), "/api/org/quizzes/" + quizId + "/questions/new", single("late"), 409))).isEqualTo("QUIZ_PUBLISHED");
        assertThat(code(put(a.admin().token(), "/api/org/questions/" + q2, single("Edit"), 409))).isEqualTo("QUESTION_IN_PUBLISHED_QUIZ");
        assertThat(code(post(a.admin().token(), "/api/org/questions/" + q2 + "/archive", null, 409))).isEqualTo("QUESTION_IN_PUBLISHED_QUIZ");
        JsonNode inUse = get(a.admin().token(), "/api/org/questions/" + q2, 200);
        assertThat(inUse.get("inPublishedQuiz").asBoolean()).isTrue();
        assertThat(inUse.get("editable").asBoolean()).isFalse();
        // duplicate gives an editable copy
        JsonNode copy = post(a.admin().token(), "/api/org/questions/" + q2 + "/duplicate", null, 200);
        put(a.admin().token(), "/api/org/questions/" + copy.get("id").asLong(), single("Edited copy"), 200);
        // unpublished again: editing works
        jdbc.update("update quizzes set status = 'DRAFT', is_active = false where quiz_id = ?", quizId);
        put(a.admin().token(), "/api/org/questions/" + q2, single("Edit now"), 200);
        // an archived quiz cannot be edited
        jdbc.update("update quizzes set status = 'ARCHIVED', is_active = false where quiz_id = ?", quizId);
        assertThat(code(put(t1.token(), "/api/org/quizzes/" + quizId, edit, 409))).isEqualTo("QUIZ_ARCHIVED");
    }

    // ------------------------------------------------------------------ 4. platform admin

    @Test
    void platformAdminActsOnPlatformQuizzesAndSeesEveryQuizReadOnly() throws Exception {
        College a = newCollege();
        Creator creator = newCreator();
        long collegeQuiz = newQuiz(a.admin().token(), "College quiz " + uniq("q"));
        long creatorQuiz = newQuiz(creator.token(), "Creator quiz " + uniq("q"));
        JsonNode platformQuiz = post(adminToken, "/api/org/quizzes", quizBody("Platform quiz " + uniq("q")), 200);
        long platformId = jdbc.queryForObject("select id from organisation where type = 'PLATFORM'", Long.class);
        assertThat(platformQuiz.get("ownerOrganisationId").asLong()).isEqualTo(platformId);
        assertThat(platformQuiz.get("visibility").asText()).isEqualTo("PLATFORM_MEMBERS");
        assertThat(platformQuiz.get("ownerType").asText()).isEqualTo("PLATFORM");

        // the admin's own list holds platform quizzes only; the cross-organisation list is read-only
        List<Long> mine = ids(get(adminToken, "/api/org/quizzes?limit=100", 200));
        assertThat(mine).contains(platformQuiz.get("id").asLong()).doesNotContain(collegeQuiz, creatorQuiz);
        get(adminToken, "/api/org/quizzes/" + collegeQuiz, 404);
        put(adminToken, "/api/org/quizzes/" + collegeQuiz, quizBody("x"), 404);

        JsonNode all = get(adminToken, "/api/admin/quizzes?limit=100", 200);
        assertThat(ids(all)).contains(collegeQuiz, creatorQuiz, platformQuiz.get("id").asLong());
        assertThat(ids(get(adminToken, "/api/admin/quizzes?ownerType=COLLEGE&limit=100", 200))).contains(collegeQuiz).doesNotContain(creatorQuiz);
        assertThat(ids(get(adminToken, "/api/admin/quizzes?ownerType=INDIVIDUAL&limit=100", 200))).contains(creatorQuiz).doesNotContain(collegeQuiz);
        assertThat(ids(get(adminToken, "/api/admin/quizzes?ownerId=" + a.id(), 200))).containsExactly(collegeQuiz);
        JsonNode row = get(adminToken, "/api/admin/quizzes/" + collegeQuiz, 200);
        assertThat(row.get("ownerName").asText()).startsWith("Quiz College");
        assertThat(row.get("ownerType").asText()).isEqualTo("COLLEGE");
        get(a.admin().token(), "/api/admin/quizzes", 403);
        get(creator.token(), "/api/admin/quizzes", 403);
        post(adminToken, "/api/admin/quizzes", quizBody("x"), 405);
    }

    // ------------------------------------------------------------------ 5. CSV

    MockHttpServletResponse download(String tok, String url) throws Exception {
        var res = mvc.perform(request(HttpMethod.GET, url).header("Authorization", "Bearer " + tok)).andReturn().getResponse();
        assertThat(res.getStatus()).as(url).isEqualTo(200);
        return res;
    }

    JsonNode uploadCsv(String tok, String csv, int expected) throws Exception {
        var res = mvc.perform(multipart("/api/org/questions/import").file(new MockMultipartFile("file", "q.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                .header("Authorization", "Bearer " + tok)).andReturn().getResponse();
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as(text).isEqualTo(expected);
        return json.readTree(text);
    }

    @Test
    void csvExportThenImportRoundTripsAllTypesAndNeutralisesFormulas() throws Exception {
        College a = newCollege(), b = newCollege();
        Person teacher = member(a, "TEACHER");
        String tok = a.admin().token();
        String formula = "=HYPERLINK(\"http://evil.example\",\"click\")";
        post(tok, "/api/org/questions", Map.of("type", "SINGLE_CHOICE", "content", formula, "marks", 2.5, "negativeMarks", 0.5, "explanation", "+cmd", "options", List.of(
                Map.of("text", "@SUM(1)", "correct", false), Map.of("text", "-1+1", "correct", true), Map.of("text", "plain, with comma", "correct", false))), 200);
        post(tok, "/api/org/questions", Map.of("type", "MULTIPLE_CHOICE", "content", "Multi \"quoted\"", "options", List.of(
                Map.of("text", "A", "correct", true), Map.of("text", "B", "correct", false), Map.of("text", "C", "correct", true))), 200);
        post(tok, "/api/org/questions", Map.of("type", "TRUE_FALSE", "content", "Sky is blue", "options", List.of(Map.of("text", "True", "correct", true), Map.of("text", "False", "correct", false))), 200);
        post(tok, "/api/org/questions", Map.of("type", "SHORT_ANSWER", "content", "Capital?", "acceptedAnswers", List.of(Map.of("answer", "Paris", "caseSensitive", false), Map.of("answer", "a|b", "caseSensitive", false))), 200);
        post(tok, "/api/org/questions", Map.of("type", "DESCRIPTIVE", "content", "Explain\nlines", "marks", 10), 200);

        MockHttpServletResponse exported = download(tok, "/api/org/questions/export.csv");
        String csv = exported.getContentAsString(StandardCharsets.UTF_8);
        assertThat(exported.getContentType()).startsWith("text/csv");
        assertThat(exported.getHeader("Content-Disposition")).contains("attachment");
        assertThat(csv).startsWith("\uFEFFtype,question,option_1");
        // formulas are neutralised: no cell starts with = + - @
        assertThat(csv).contains("'=HYPERLINK").contains("'@SUM(1)").contains("'-1+1").contains("'+cmd");
        assertThat(csv).doesNotContain(",=HYPERLINK").doesNotContain("\n=HYPERLINK");

        // import the file into an empty college: preview, then commit
        JsonNode preview = uploadCsv(b.admin().token(), csv, 200);
        assertThat(preview.get("status").asText()).isEqualTo("PREVIEWED");
        assertThat(preview.get("totalRows").asInt()).isEqualTo(5);
        assertThat(preview.get("validRows").asInt()).isEqualTo(5);
        assertThat(preview.get("errorRows").asInt()).isZero();
        long importId = preview.get("id").asLong();
        assertThat(ids(get(b.admin().token(), "/api/org/questions", 200))).isEmpty(); // nothing created by the preview
        get(a.admin().token(), "/api/org/questions/import/" + importId, 404); // another college cannot see it
        post(a.admin().token(), "/api/org/questions/import/" + importId + "/commit", null, 404);
        JsonNode rows = get(b.admin().token(), "/api/org/questions/import/" + importId + "/rows?limit=2", 200);
        assertThat(rows.get("items")).hasSize(2);
        assertThat(rows.get("nextCursor").isNull()).isFalse();
        JsonNode done = post(b.admin().token(), "/api/org/questions/import/" + importId + "/commit", null, 200);
        assertThat(done.get("status").asText()).isEqualTo("IMPORTED");
        assertThat(done.get("createdCount").asInt()).isEqualTo(5);
        assertThat(code(post(b.admin().token(), "/api/org/questions/import/" + importId + "/commit", null, 409))).isEqualTo("CONFLICT");

        // identical content after the round trip, formulas stored as the original text (not with the apostrophe)
        JsonNode imported = get(b.admin().token(), "/api/org/questions?limit=100", 200).get("items");
        assertThat(imported).hasSize(5);
        Map<String, JsonNode> byContent = new HashMap<>();
        imported.forEach(q -> byContent.put(q.get("content").asText(), q));
        assertThat(byContent).containsKeys(formula, "Multi \"quoted\"", "Sky is blue", "Capital?", "Explain\nlines");
        JsonNode f = byContent.get(formula);
        assertThat(f.get("marks").decimalValue()).isEqualByComparingTo("2.5");
        assertThat(f.get("negativeMarks").decimalValue()).isEqualByComparingTo("0.5");
        assertThat(f.get("explanation").asText()).isEqualTo("+cmd");
        assertThat(f.at("/options/0/text").asText()).isEqualTo("@SUM(1)");
        assertThat(f.at("/options/1/correct").asBoolean()).isTrue();
        assertThat(f.at("/options/2/text").asText()).isEqualTo("plain, with comma");
        assertThat(byContent.get("Multi \"quoted\"").get("options").get(2).get("correct").asBoolean()).isTrue();
        assertThat(byContent.get("Capital?").at("/acceptedAnswers/1/answer").asText()).isEqualTo("a|b");
        assertThat(byContent.get("Explain\nlines").get("marks").decimalValue()).isEqualByComparingTo("10");
        assertThat(byContent.get("Sky is blue").at("/options/0/correct").asBoolean()).isTrue();
        // the import is audited, owned by the importing college, and the original college is untouched
        assertThat(audit("QUESTIONS_IMPORTED", b.id())).isEqualTo(1);
        assertThat(ids(get(tok, "/api/org/questions?limit=100", 200))).hasSize(5);

        // a hostile file: a formula in a cell is data, never executed, and comes back neutralised on export
        String hostile = "type,question,option_1,option_2,correct\nSINGLE_CHOICE,=cmd|' /C calc'!A0,+1,-1,2\n";
        long hid = uploadCsv(teacher.token(), hostile, 200).get("id").asLong();
        post(teacher.token(), "/api/org/questions/import/" + hid + "/commit", null, 200);
        assertThat(download(teacher.token(), "/api/org/questions/export.csv?mine=true").getContentAsString(StandardCharsets.UTF_8))
                .contains("'=cmd|' /C calc'!A0").contains("'+1").contains("'-1");
    }

    @Test
    void csvImportReportsEveryRowErrorAndImportsNothingUntilCommitted() throws Exception {
        College a = newCollege();
        String tok = a.admin().token();
        String csv = "type,question,option_1,option_2,option_3,correct,accepted_answers,marks,category\n"
                + "SINGLE_CHOICE,Good one,A,B,C,2,,3,\n"
                + "SINGLE_CHOICE,No correct,A,B,,,,,\n"
                + "SINGLE_CHOICE,Correct points to empty,A,B,,3,,,\n"
                + "SHORT_ANSWER,Short without answers,,,,,,,\n"
                + "TRUE_FALSE,Needs true or false,,,,,,,\n"
                + "NOPE,Unknown type,,,,,,,\n"
                + "DESCRIPTIVE,Bad marks,,,,,,abc,\n"
                + "DESCRIPTIVE,Unknown category,,,,,,,No such subject\n"
                + "MULTIPLE_CHOICE,Fine multi,A,B,C,1;3,,,\n";
        JsonNode preview = uploadCsv(tok, csv, 200);
        assertThat(preview.get("totalRows").asInt()).isEqualTo(9);
        assertThat(preview.get("validRows").asInt()).isEqualTo(2);
        assertThat(preview.get("errorRows").asInt()).isEqualTo(7);
        long id = preview.get("id").asLong();
        JsonNode errs = get(tok, "/api/org/questions/import/" + id + "/rows?outcome=ERROR&limit=100", 200).get("items");
        assertThat(errs).hasSize(7);
        assertThat(errs.get(0).at("/errors/correct").isTextual()).isTrue();
        assertThat(errs.get(4).at("/errors/type").isTextual()).isTrue();
        assertThat(errs.get(5).at("/errors/marks").isTextual()).isTrue();
        assertThat(errs.get(6).at("/errors/category").isTextual()).isTrue();
        assertThat(errs.get(0).get("rowNo").asInt()).isEqualTo(3); // spreadsheet row: header is row 1
        String errorsCsv = download(tok, "/api/org/questions/import/" + id + "/errors.csv").getContentAsString(StandardCharsets.UTF_8);
        assertThat(errorsCsv).contains("errors").contains("No correct");
        assertThat(ids(get(tok, "/api/org/questions", 200))).isEmpty();

        // commit creates only the valid rows; cancel works only on a previewed import
        JsonNode done = post(tok, "/api/org/questions/import/" + id + "/commit", null, 200);
        assertThat(done.get("createdCount").asInt()).isEqualTo(2);
        assertThat(done.get("skippedCount").asInt()).isEqualTo(7);
        assertThat(ids(get(tok, "/api/org/questions", 200))).hasSize(2);
        post(tok, "/api/org/questions/import/" + id + "/cancel", null, 409);
        long id2 = uploadCsv(tok, csv, 200).get("id").asLong();
        assertThat(post(tok, "/api/org/questions/import/" + id2 + "/cancel", null, 200).get("status").asText()).isEqualTo("CANCELLED");
        post(tok, "/api/org/questions/import/" + id2 + "/commit", null, 409);
        assertThat(get(tok, "/api/org/questions/import?limit=10", 200).get("items").size()).isGreaterThanOrEqualTo(2);

        // file problems are 400 on "file"
        assertThat(uploadCsv(tok, "type,option_1\nSINGLE_CHOICE,A\n", 400).at("/error/fields/file").isTextual()).isTrue(); // no question column
        assertThat(uploadCsv(tok, "", 400).at("/error/fields/file").isTextual()).isTrue();
        // the template is available; students have no access
        String template = download(tok, "/api/org/questions/import/template").getContentAsString(StandardCharsets.UTF_8);
        assertThat(template).contains("SINGLE_CHOICE").contains("TRUE_FALSE");
        get(member(a, "STUDENT").token(), "/api/org/questions/export.csv", 403);
    }

    // ------------------------------------------------------------------ 6. the old catalogue endpoints on the new tables

    @Test
    void oldCatalogueEndpointsKeepTheirShapeOnTheNewTables() throws Exception {
        long cat = post(adminToken, "/api/category/", Map.of("title", uniq("Legacy cat")), 200).get("catId").asLong();
        JsonNode quiz = post(adminToken, "/api/quiz/", Map.of("title", "Legacy quiz " + uniq("q"), "description", "d", "isActive", true, "category", Map.of("catId", cat)), 200);
        long quizId = quiz.get("quizId").asLong();
        // the original six fields, plus (6e) maxMarks and the caller's attemptsUsed; unset optional figures (duration, instructions, limits, window) are omitted
        assertThat(quiz.fieldNames()).toIterable().containsExactlyInAnyOrder("quizId", "title", "description", "isActive", "numOfQuestions", "category", "maxMarks", "attemptsUsed");
        assertThat(quiz.get("isActive").asBoolean()).isTrue();
        assertThat(quiz.get("numOfQuestions").asInt()).isZero();
        assertThat(count("select count(*) from quizzes where quiz_id = ? and status = 'PUBLISHED' and visibility = 'PLATFORM_MEMBERS' and is_active", quizId)).isEqualTo(1);

        JsonNode q = post(adminToken, "/api/question/", Map.of("content", "Capital?", "option1", "Rome", "option2", "Paris", "option3", "", "option4", "Oslo",
                "answer", "option2", "quiz", Map.of("quizId", quizId)), 200);
        assertThat(q.fieldNames()).toIterable().containsExactlyInAnyOrder("quesId", "content", "option1", "option2", "option3", "answer", "quiz", "marks");
        assertThat(q.get("answer").asText()).isEqualTo("option2");
        assertThat(q.at("/quiz/quizId").asLong()).isEqualTo(quizId);
        long quesId = q.get("quesId").asLong();
        assertThat(count("select count(*) from question_option where question_id = ?", quesId)).isEqualTo(3);
        assertThat(count("select count(*) from quiz_question where quiz_id = ? and question_id = ?", quizId, quesId)).isEqualTo(1);
        // the answer must point at an option with text
        post(adminToken, "/api/question/", Map.of("content", "x", "option1", "a", "answer", "option3", "quiz", Map.of("quizId", quizId)), 400);

        // a student sees the published quiz and its questions, without the answer
        Person student = registerUser();
        assertThat(get(student.token(), "/api/quiz/" + quizId, 200).get("numOfQuestions").asInt()).isEqualTo(1);
        List<Long> visible = new ArrayList<>();
        get(student.token(), "/api/quiz/", 200).forEach(n -> visible.add(n.get("quizId").asLong()));
        assertThat(visible).contains(quizId);
        JsonNode forStudent = get(student.token(), "/api/question/?quizId=" + quizId, 200);
        assertThat(forStudent).hasSize(1);
        assertThat(forStudent.get(0).has("answer")).isFalse();
        assertThat(forStudent.get(0).get("option2").asText()).isEqualTo("Paris");
        assertThat(get(adminToken, "/api/question/" + quesId, 200).get("answer").asText()).isEqualTo("option2");

        // score: the question's marks (5 by default) for a correct answer
        JsonNode result = post(student.token(), "/api/quizResult/submit?quizId=" + quizId, Map.of(String.valueOf(quesId), "option2"), 200);
        assertThat(result.get("totalObtainedMarks").floatValue()).isEqualTo(5f);
        assertThat(result.fieldNames()).toIterable().containsExactlyInAnyOrder("quizResId", "userId", "totalObtainedMarks", "attemptDatetime", "quiz");
        assertThat(result.at("/quiz/numOfQuestions").asInt()).isEqualTo(1);
        assertThat(post(student.token(), "/api/quizResult/submit?quizId=" + quizId, Map.of(String.valueOf(quesId), "option1"), 200).get("totalObtainedMarks").floatValue()).isZero();

        // 6e: the legacy views carry real figures (1 question x 5 marks) and the question carries its marks
        JsonNode view = get(student.token(), "/api/quiz/" + quizId, 200);
        assertThat(view.get("maxMarks").decimalValue()).isEqualByComparingTo("5");
        assertThat(view.get("attemptsUsed").asLong()).isEqualTo(2);
        assertThat(get(student.token(), "/api/question/?quizId=" + quizId, 200).get(0).get("marks").decimalValue()).isEqualByComparingTo("5");
        // 6e: an empty or missing quizId is a 400, not a 500
        assertThat(code(get(student.token(), "/api/question/?quizId=", 400))).isEqualTo("VALIDATION");

        // 6e: the old isActive flag follows the new rule: a quiz with attempts cannot be unpublished (it used to be allowed)
        assertThat(code(put(adminToken, "/api/quiz/" + quizId, Map.of("title", quiz.get("title").asText(), "isActive", false, "category", Map.of("catId", cat)), 409)))
                .isEqualTo("QUIZ_HAS_ATTEMPTS");
        // archive it instead: students no longer see it; a college quiz is never visible here
        post(adminToken, "/api/org/quizzes/" + quizId + "/archive", null, 200);
        get(student.token(), "/api/quiz/" + quizId, 404);
        get(student.token(), "/api/question/?quizId=" + quizId, 404);
        post(student.token(), "/api/quizResult/submit?quizId=" + quizId, Map.of(), 404);
        College c = newCollege();
        long collegeQuiz = newQuiz(c.admin().token(), "College only " + uniq("q"));
        get(adminToken, "/api/quiz/" + collegeQuiz, 404);
        get(student.token(), "/api/quiz/" + collegeQuiz, 404);
        // a quiz with results cannot be deleted; deleting a quiz deletes its own questions
        send(HttpMethod.DELETE, adminToken, "/api/quiz/" + quizId, null, 409);
        long other = post(adminToken, "/api/quiz/", Map.of("title", "To delete " + uniq("q"), "category", Map.of("catId", cat)), 200).get("quizId").asLong();
        long ownQuestion = post(adminToken, "/api/question/", Map.of("content", "gone", "option1", "a", "option2", "b", "answer", "option1", "quiz", Map.of("quizId", other)), 200).get("quesId").asLong();
        send(HttpMethod.DELETE, adminToken, "/api/quiz/" + other, null, 200);
        assertThat(count("select count(*) from questions where ques_id = ?", ownQuestion)).isZero();
        send(HttpMethod.DELETE, adminToken, "/api/category/" + cat, null, 409);
    }
}
