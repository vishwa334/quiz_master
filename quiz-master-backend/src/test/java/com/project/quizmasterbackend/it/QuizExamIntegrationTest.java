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

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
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
 * Phase 6 (piece 6c) end to end on the real PostgreSQL schema "it_test" with real JWTs: the quiz state machine and publish
 * checks, the visibility matrix, assignments (teacher scope) and their emails, the exam window / attempt limit /
 * exam-engine rules of the old exam endpoints, and the student exam list.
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
class QuizExamIntegrationTest {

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


    // ------------------------------------------------------------------ extra helpers (6c)

    record Member(String token, long userId, String email) {}

    long newDept(College c) throws Exception {
        return post(c.admin().token(), "/api/org/departments", Map.of("name", "Dept " + uniq("d")), 200).get("id").asLong();
    }

    /** A college member of the given role in the given departments (a student belongs to exactly one). */
    Member memberIn(College c, String role, Long... depts) throws Exception {
        String user = uniq(role.toLowerCase().substring(0, 3));
        Map<String, Object> body = new HashMap<>(Map.of("firstName", "Mem", "lastName", "Ber", "email", user + "@example.test",
                "username", user, "role", role, "departmentIds", List.of(depts)));
        if (role.equals("STUDENT")) body.put("registrationNo", "R" + uniq("r"));
        JsonNode r = post(c.admin().token(), "/api/org/members", body, 200);
        String temp = r.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        long userId = jdbc.queryForObject("select user_id from users where username = ?", Long.class, user);
        return new Member(login(user, PW).get("jwtToken").asText(), userId, user + "@example.test");
    }

    /** A quiz with one fresh question, ready to publish. */
    long readyQuiz(String token, String title) throws Exception {
        long id = newQuiz(token, title);
        post(token, "/api/org/quizzes/" + id + "/questions/new", single("Q " + uniq("x")), 200);
        return id;
    }

    long publishedQuiz(String token, String title) throws Exception {
        long id = readyQuiz(token, title);
        post(token, "/api/org/quizzes/" + id + "/publish", null, 200);
        return id;
    }

    void assignDepartment(String token, long quizId, long deptId) throws Exception {
        post(token, "/api/org/quizzes/" + quizId + "/assignments", Map.of("departmentIds", List.of(deptId)), 200);
    }

    void window(long quizId, Instant starts, Instant ends) {
        jdbc.update("update quizzes set starts_at = ?, ends_at = ? where quiz_id = ?",
                starts == null ? null : Timestamp.from(starts), ends == null ? null : Timestamp.from(ends), quizId);
    }

    String status(long quizId) {
        return jdbc.queryForObject("select status from quizzes where quiz_id = ?", String.class, quizId);
    }

    List<Long> allExamIds(String token, String query) throws Exception {
        List<Long> out = new ArrayList<>();
        Long cursor = null;
        do {
            JsonNode page = get(token, "/api/me/exams?limit=100" + (query.isEmpty() ? "" : "&" + query) + (cursor == null ? "" : "&cursor=" + cursor), 200);
            out.addAll(ids(page));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asLong();
        } while (cursor != null);
        return out;
    }

    JsonNode examCard(String token, long quizId) throws Exception {
        Long cursor = null;
        do {
            JsonNode page = get(token, "/api/me/exams?limit=100" + (cursor == null ? "" : "&cursor=" + cursor), 200);
            for (JsonNode n : page.get("items")) if (n.get("id").asLong() == quizId) return n;
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asLong();
        } while (cursor != null);
        return null;
    }

    // ------------------------------------------------------------------ 1. state machine

    @Test
    void quizMovesThroughEveryTransitionAndKeepsTheLegacyFlagInStep() throws Exception {
        College a = newCollege(), b = newCollege();
        Person t1 = member(a, "TEACHER"), t2 = member(a, "TEACHER");
        Member student = memberIn(a, "STUDENT", newDept(a));
        long id = readyQuiz(t1.token(), "Lifecycle " + uniq("q"));
        String url = "/api/org/quizzes/" + id;
        assertThat(status(id)).isEqualTo("DRAFT");

        // who may move it: the author and the college admin; a colleague 403, another college 404, student 403, anonymous 401
        post(t2.token(), url + "/publish", null, 403);
        post(b.admin().token(), url + "/publish", null, 404);
        post(student.token(), url + "/publish", null, 403);
        post(null, url + "/publish", null, 401);

        // DRAFT -> PUBLISHED
        JsonNode published = post(t1.token(), url + "/publish", null, 200);
        assertThat(published.get("status").asText()).isEqualTo("PUBLISHED");
        assertThat(published.get("publishedAt").isNull()).isFalse();
        assertThat(count("select is_active::int from quizzes where quiz_id = ?", id)).isEqualTo(1);
        // illegal: publish again, restore a published quiz
        assertThat(code(post(t1.token(), url + "/publish", null, 409))).isEqualTo("INVALID_TRANSITION");
        assertThat(code(post(t1.token(), url + "/restore", null, 409))).isEqualTo("INVALID_TRANSITION");
        // a published quiz is locked for question changes (6b rule still holds)
        assertThat(code(put(t1.token(), url + "/questions", Map.of("questions", List.of()), 409))).isEqualTo("QUIZ_PUBLISHED");

        // PUBLISHED -> DRAFT while nobody attempted it
        assertThat(post(t1.token(), url + "/unpublish", null, 200).get("status").asText()).isEqualTo("DRAFT");
        assertThat(count("select is_active::int from quizzes where quiz_id = ?", id)).isZero();
        assertThat(code(post(t1.token(), url + "/unpublish", null, 409))).isEqualTo("INVALID_TRANSITION");

        // DRAFT -> ARCHIVED -> DRAFT, and an archived quiz cannot be published or archived again
        assertThat(post(t1.token(), url + "/archive", null, 200).get("status").asText()).isEqualTo("ARCHIVED");
        assertThat(code(post(t1.token(), url + "/archive", null, 409))).isEqualTo("INVALID_TRANSITION");
        assertThat(code(post(t1.token(), url + "/publish", null, 409))).isEqualTo("INVALID_TRANSITION");
        assertThat(code(post(t1.token(), url + "/unpublish", null, 409))).isEqualTo("INVALID_TRANSITION");
        assertThat(post(a.admin().token(), url + "/restore", null, 200).get("status").asText()).isEqualTo("DRAFT");
        assertThat(code(post(t1.token(), url + "/restore", null, 409))).isEqualTo("INVALID_TRANSITION");

        // PUBLISHED -> ARCHIVED; with attempts the quiz can no longer go back to draft
        post(t1.token(), url + "/publish", null, 200);
        jdbc.update("insert into quiz_results (user_id, total_obtained_marks, attempt_datetime, quiz_quiz_id) values (?, 5, '2026-12-18 10:00:00', ?)", student.userId(), id);
        assertThat(code(post(t1.token(), url + "/unpublish", null, 409))).isEqualTo("QUIZ_HAS_ATTEMPTS");
        assertThat(status(id)).isEqualTo("PUBLISHED");
        assertThat(post(t1.token(), url + "/archive", null, 200).get("status").asText()).isEqualTo("ARCHIVED");
        assertThat(count("select is_active::int from quizzes where quiz_id = ?", id)).isZero();

        // audit: every move leaves a row
        assertThat(count("select count(*) from audit_log where target_type = 'QUIZ' and target_id = ? and action = 'QUIZ_PUBLISHED'", id)).isEqualTo(2);
        assertThat(count("select count(*) from audit_log where target_type = 'QUIZ' and target_id = ? and action = 'QUIZ_UNPUBLISHED'", id)).isEqualTo(1);
        assertThat(count("select count(*) from audit_log where target_type = 'QUIZ' and target_id = ? and action = 'QUIZ_ARCHIVED'", id)).isEqualTo(2);
        assertThat(count("select count(*) from audit_log where target_type = 'QUIZ' and target_id = ? and action = 'QUIZ_RESTORED'", id)).isEqualTo(1);
        assertThat(audit("QUIZ_PUBLISHED", a.id())).isGreaterThanOrEqualTo(2);
    }

    @Test
    void publishListsEveryFailedCheckAtOnce() throws Exception {
        College a = newCollege();
        String tok = a.admin().token();
        // no questions, no duration, a window that is over
        Map<String, Object> body = new HashMap<>(Map.of("title", "Not ready " + uniq("q")));
        body.put("startsAt", "2020-01-01T10:00:00Z");
        body.put("endsAt", "2020-01-02T10:00:00Z");
        long id = post(tok, "/api/org/quizzes", body, 200).get("id").asLong();
        JsonNode e = post(tok, "/api/org/quizzes/" + id + "/publish", null, 422);
        assertThat(code(e)).isEqualTo("QUIZ_NOT_PUBLISHABLE");
        assertThat(e.at("/error/data/questions").isTextual()).isTrue();
        assertThat(e.at("/error/data/durationMinutes").isTextual()).isTrue();
        assertThat(e.at("/error/data/endsAt").isTextual()).isTrue();
        assertThat(status(id)).isEqualTo("DRAFT");

        // an archived question in the quiz, pass marks above the total, a price and a platform-only visibility slipped in
        long q = newQuestion(tok, "Will be archived " + uniq("x"));
        put(tok, "/api/org/quizzes/" + id + "/questions", Map.of("questions", List.of(Map.of("questionId", q))), 200);
        post(tok, "/api/org/questions/" + q + "/archive", null, 200);
        jdbc.update("update quizzes set duration_minutes = 10, ends_at = null, starts_at = null, pass_marks = 50, price_paise = 100, visibility = 'PLATFORM_MEMBERS' where quiz_id = ?", id);
        JsonNode f = post(tok, "/api/org/quizzes/" + id + "/publish", null, 422);
        assertThat(f.at("/error/data").has("questions[" + q + "]")).isTrue();
        assertThat(f.at("/error/data/passMarks").isTextual()).isTrue();
        assertThat(f.at("/error/data/pricePaise").isTextual()).isTrue();
        assertThat(f.at("/error/data/visibility").isTextual()).isTrue();
        assertThat(f.at("/error/data/durationMinutes").isMissingNode()).isTrue();
        assertThat(status(id)).isEqualTo("DRAFT");
        assertThat(count("select count(*) from audit_log where target_id = ? and action = 'QUIZ_PUBLISHED'", id)).isZero();

        // fixed: publishes
        long good = readyQuiz(tok, "Ready " + uniq("q"));
        post(tok, "/api/org/quizzes/" + good + "/publish", null, 200);
    }

    @Test
    void aCreatorPublishesAPaidPublicQuizInTheirOwnWorkspaceOnly() throws Exception {
        Creator c = newCreator(), other = newCreator();
        Map<String, Object> body = quizBody("Creator paid " + uniq("q"));
        body.put("pricePaise", 4900);
        body.put("visibility", "PUBLIC");
        long id = post(c.token(), "/api/org/quizzes", body, 200).get("id").asLong();
        post(c.token(), "/api/org/quizzes/" + id + "/questions/new", single("CQ " + uniq("x")), 200);
        post(other.token(), "/api/org/quizzes/" + id + "/publish", null, 404);
        assertThat(post(c.token(), "/api/org/quizzes/" + id + "/publish", null, 200).get("status").asText()).isEqualTo("PUBLISHED");
    }

    // ------------------------------------------------------------------ 2. visibility matrix

    @Test
    void visibilityMatrixOnACollegeQuiz() throws Exception {
        College a = newCollege(), b = newCollege();
        long deptA = newDept(a), deptA2 = newDept(a);
        Person teacher = member(a, "TEACHER");
        Member assigned = memberIn(a, "STUDENT", deptA), direct = memberIn(a, "STUDENT", deptA2), unassigned = memberIn(a, "STUDENT", deptA2);
        Member otherCollege = memberIn(b, "STUDENT", newDept(b));
        Creator creator = newCreator();
        String admin = a.admin().token();

        // ORGANISATION: assigned through the department, or directly to the student
        long org = readyQuiz(admin, "Org quiz " + uniq("q"));
        assignDepartment(admin, org, deptA);
        post(admin, "/api/org/quizzes/" + org + "/assignments", Map.of("userIds", List.of(direct.userId())), 200);
        // not visible while a draft, to anyone but staff
        get(assigned.token(), "/api/quiz/" + org, 404);
        get(teacher.token(), "/api/quiz/" + org, 200);
        post(admin, "/api/org/quizzes/" + org + "/publish", null, 200);
        get(null, "/api/quiz/" + org, 401);
        get(assigned.token(), "/api/quiz/" + org, 200);
        get(direct.token(), "/api/quiz/" + org, 200);
        get(unassigned.token(), "/api/quiz/" + org, 404);
        get(otherCollege.token(), "/api/quiz/" + org, 404);
        get(teacher.token(), "/api/quiz/" + org, 200);
        get(admin, "/api/quiz/" + org, 200);
        get(creator.token(), "/api/quiz/" + org, 404);
        get(adminToken, "/api/quiz/" + org, 404);

        // PRIVATE: staff of the owner only, even for the assigned student
        long priv = readyQuiz(admin, "Private quiz " + uniq("q"));
        assignDepartment(admin, priv, deptA);
        Map<String, Object> pv = quizBody("Private quiz " + uniq("q"));
        pv.put("visibility", "PRIVATE");
        put(admin, "/api/org/quizzes/" + priv, pv, 200);
        post(admin, "/api/org/quizzes/" + priv + "/publish", null, 200);
        get(assigned.token(), "/api/quiz/" + priv, 404);
        get(unassigned.token(), "/api/quiz/" + priv, 404);
        get(otherCollege.token(), "/api/quiz/" + priv, 404);
        get(creator.token(), "/api/quiz/" + priv, 404);
        get(adminToken, "/api/quiz/" + priv, 404);
        get(teacher.token(), "/api/quiz/" + priv, 200);
        get(admin, "/api/quiz/" + priv, 200);

        // PUBLIC: every logged-in user; anonymous is refused by the API (the public page is Phase 7)
        long pub = readyQuiz(admin, "Public quiz " + uniq("q"));
        Map<String, Object> pb = quizBody("Public quiz " + uniq("q"));
        pb.put("visibility", "PUBLIC");
        put(admin, "/api/org/quizzes/" + pub, pb, 200);
        post(admin, "/api/org/quizzes/" + pub + "/publish", null, 200);
        for (String tok : List.of(assigned.token(), unassigned.token(), otherCollege.token(), creator.token(), adminToken, teacher.token(), admin)) {
            get(tok, "/api/quiz/" + pub, 200);
        }
        get(null, "/api/quiz/" + pub, 401);

        // the listing for staff never leaks across colleges either
        assertThat(ids(get(b.admin().token(), "/api/org/quizzes?limit=100", 200))).doesNotContain(org, priv, pub);
    }

    @Test
    void visibilityMatrixOnAPlatformQuiz() throws Exception {
        College a = newCollege();
        Person teacher = member(a, "TEACHER");
        Member student = memberIn(a, "STUDENT", newDept(a));
        Creator creator = newCreator();
        Person plain = registerUser();

        // PLATFORM_MEMBERS (the default for the platform): every logged-in user once published
        long members = readyQuiz(adminToken, "Platform members " + uniq("q"));
        get(plain.token(), "/api/quiz/" + members, 404);
        post(adminToken, "/api/org/quizzes/" + members + "/publish", null, 200);
        for (String tok : List.of(plain.token(), student.token(), teacher.token(), creator.token(), adminToken)) get(tok, "/api/quiz/" + members, 200);
        get(null, "/api/quiz/" + members, 401);

        // PRIVATE: the platform admin only
        long priv = readyQuiz(adminToken, "Platform private " + uniq("q"));
        Map<String, Object> pv = quizBody("Platform private " + uniq("q"));
        pv.put("visibility", "PRIVATE");
        put(adminToken, "/api/org/quizzes/" + priv, pv, 200);
        post(adminToken, "/api/org/quizzes/" + priv + "/publish", null, 200);
        for (String tok : List.of(plain.token(), student.token(), teacher.token(), creator.token())) get(tok, "/api/quiz/" + priv, 404);
        get(adminToken, "/api/quiz/" + priv, 200);
    }

    // ------------------------------------------------------------------ 3. assignments

    @Test
    void assignmentPermissionsAndTeacherScope() throws Exception {
        College a = newCollege(), b = newCollege();
        long d1 = newDept(a), d2 = newDept(a), foreign = newDept(b);
        Member teacher = memberIn(a, "TEACHER", d1);
        Member s1 = memberIn(a, "STUDENT", d1), s2 = memberIn(a, "STUDENT", d2);
        Member otherStudent = memberIn(b, "STUDENT", foreign);
        Creator creator = newCreator();
        String admin = a.admin().token();
        long quiz = readyQuiz(teacher.token(), "Assign me " + uniq("q"));
        String url = "/api/org/quizzes/" + quiz + "/assignments";

        // roles: students and anonymous refused, other college 404
        get(s1.token(), url, 403);
        post(s1.token(), url, Map.of("departmentIds", List.of(d1)), 403);
        get(null, url, 401);
        get(b.admin().token(), url, 404);
        post(b.admin().token(), url, Map.of("departmentIds", List.of(foreign)), 404);

        // the teacher: own department yes, the other department and its students no
        assertThat(post(teacher.token(), url, Map.of("departmentIds", List.of(d1)), 200).at("/created/0/studentCount").asInt()).isEqualTo(1);
        post(teacher.token(), url, Map.of("departmentIds", List.of(d2)), 403);
        post(teacher.token(), url, Map.of("userIds", List.of(s2.userId())), 403);
        post(teacher.token(), url, Map.of("departmentIds", List.of(d1, d2)), 403);
        // nothing was half-done by the refused calls
        assertThat(count("select count(*) from quiz_assignment where quiz_id = ?", quiz)).isEqualTo(1);
        // the same department again is not duplicated
        JsonNode again = post(teacher.token(), url, Map.of("departmentIds", List.of(d1)), 200);
        assertThat(again.get("created")).isEmpty();
        assertThat(again.get("alreadyAssigned").asInt()).isEqualTo(1);
        // one student of the teacher's department directly
        JsonNode one = post(teacher.token(), url, Map.of("userIds", List.of(s1.userId())), 200);
        assertThat(one.at("/created/0/targetType").asText()).isEqualTo("STUDENT");
        long directId = one.at("/created/0/id").asLong();

        // the college admin: anywhere in the college, never in another college
        long adminDept = post(admin, url, Map.of("departmentIds", List.of(d2)), 200).at("/created/0/id").asLong();
        post(admin, url, Map.of("userIds", List.of(otherStudent.userId())), 404);
        post(admin, url, Map.of("departmentIds", List.of(foreign)), 404);
        post(admin, url, Map.of("userIds", List.of(999999999L)), 404);
        // a teacher is not a student target
        post(admin, url, Map.of("userIds", List.of(teacher.userId())), 404);

        // validation: empty request, null id
        assertThat(code(post(admin, url, Map.of(), 400))).isEqualTo("VALIDATION_FAILED");
        post(admin, url, "{\"departmentIds\":[null]}", 400);

        // listing: the admin sees all three, the teacher only what is in their scope (department 1 and student 1)
        JsonNode all = get(admin, url, 200);
        assertThat(all.get("items")).hasSize(3);
        JsonNode mine = get(teacher.token(), url, 200);
        assertThat(mine.get("items")).hasSize(2);
        for (JsonNode n : mine.get("items")) assertThat(n.get("id").asLong()).isNotEqualTo(adminDept);
        JsonNode paged = get(admin, url + "?limit=2", 200);
        assertThat(paged.get("items")).hasSize(2);
        assertThat(paged.get("nextCursor").isNull()).isFalse();
        assertThat(get(admin, url + "?limit=2&cursor=" + paged.get("nextCursor").asLong(), 200).get("items")).hasSize(1);

        // unassign: a teacher only inside their scope, others' ids 404, a made-up id 404
        send(HttpMethod.DELETE, teacher.token(), url + "/" + adminDept, null, 403);
        send(HttpMethod.DELETE, b.admin().token(), url + "/" + adminDept, null, 404);
        send(HttpMethod.DELETE, admin, url + "/999999999", null, 404);
        send(HttpMethod.DELETE, teacher.token(), url + "/" + directId, null, 204);
        send(HttpMethod.DELETE, admin, url + "/" + adminDept, null, 204);
        assertThat(count("select count(*) from quiz_assignment where quiz_id = ?", quiz)).isEqualTo(1);
        assertThat(audit("QUIZ_ASSIGNED", a.id())).isEqualTo(3);
        assertThat(audit("QUIZ_UNASSIGNED", a.id())).isEqualTo(2);

        // only college quizzes shared with the college can be assigned; creators and the platform admin cannot assign
        Map<String, Object> priv = quizBody("Private " + uniq("q"));
        priv.put("visibility", "PRIVATE");
        long privateQuiz = post(admin, "/api/org/quizzes", priv, 200).get("id").asLong();
        assertThat(code(post(admin, "/api/org/quizzes/" + privateQuiz + "/assignments", Map.of("departmentIds", List.of(d1)), 409))).isEqualTo("QUIZ_NOT_ASSIGNABLE");
        long creatorQuiz = newQuiz(creator.token(), "Creator " + uniq("q"));
        post(creator.token(), "/api/org/quizzes/" + creatorQuiz + "/assignments", Map.of("departmentIds", List.of(d1)), 403);
        long platformQuiz = newQuiz(adminToken, "Platform " + uniq("q"));
        post(adminToken, "/api/org/quizzes/" + platformQuiz + "/assignments", Map.of("departmentIds", List.of(d1)), 403);
        // an archived quiz cannot receive assignments
        post(admin, "/api/org/quizzes/" + quiz + "/archive", null, 200);
        assertThat(code(post(admin, url, Map.of("departmentIds", List.of(d1)), 409))).isEqualTo("QUIZ_ARCHIVED");

        // an archived department cannot receive quizzes
        long gone = newDept(a);
        post(admin, "/api/org/departments/" + gone + "/archive", null, 200);
        long fresh = readyQuiz(admin, "Fresh " + uniq("q"));
        assertThat(post(admin, "/api/org/quizzes/" + fresh + "/assignments", Map.of("departmentIds", List.of(gone)), 400).at("/error/fields/departmentIds").isTextual()).isTrue();
    }

    @Test
    void assigningQueuesOneEmailPerActiveStudentOnceTheQuizIsPublished() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member s1 = memberIn(a, "STUDENT", d), s2 = memberIn(a, "STUDENT", d), suspended = memberIn(a, "STUDENT", d), direct = memberIn(a, "STUDENT", newDept(a));
        Member teacher = memberIn(a, "TEACHER", d);
        jdbc.update("update membership set status = 'SUSPENDED' where user_id = ? and organisation_id = ?", suspended.userId(), a.id());
        String admin = a.admin().token();
        String title = "Mail <b>quiz</b> " + uniq("q");
        long quiz = readyQuiz(admin, title);
        Map<String, Object> edit = quizBody(title);
        edit.put("startsAt", "2027-03-05T04:30:00Z");
        edit.put("endsAt", "2027-03-05T06:30:00Z");
        put(admin, "/api/org/quizzes/" + quiz, edit, 200);

        // assigned while a draft: nothing is sent yet (the link would lead nowhere)
        long assignmentId = post(admin, "/api/org/quizzes/" + quiz + "/assignments", Map.of("departmentIds", List.of(d)), 200).at("/created/0/id").asLong();
        assertThat(count("select count(*) from email_outbox where dedupe_key like ?", "assign:" + assignmentId + ":%")).isZero();

        // publishing queues one email per ACTIVE student of the department (not the suspended one, not the teacher)
        post(admin, "/api/org/quizzes/" + quiz + "/publish", null, 200);
        assertThat(count("select count(*) from email_outbox where dedupe_key like ?", "assign:" + assignmentId + ":%")).isEqualTo(2);
        for (Member s : List.of(s1, s2)) {
            assertThat(count("select count(*) from email_outbox where dedupe_key = ? and to_address = ? and template = 'quiz-assigned' and status = 'QUEUED' and organisation_id = ?",
                    "assign:" + assignmentId + ":" + s.userId(), s.email(), a.id())).isEqualTo(1);
        }
        assertThat(count("select count(*) from email_outbox where dedupe_key = ?", "assign:" + assignmentId + ":" + suspended.userId())).isZero();
        assertThat(count("select count(*) from email_outbox where dedupe_key = ?", "assign:" + assignmentId + ":" + teacher.userId())).isZero();
        String key = "assign:" + assignmentId + ":" + s1.userId();
        String html = jdbc.queryForObject("select body_html from email_outbox where dedupe_key = ?", String.class, key);
        String text = jdbc.queryForObject("select body_text from email_outbox where dedupe_key = ?", String.class, key);
        String subject = jdbc.queryForObject("select subject from email_outbox where dedupe_key = ?", String.class, key);
        assertThat(html).contains("&lt;b&gt;quiz&lt;/b&gt;").doesNotContain("<b>quiz</b>");
        assertThat(text).contains("2027-03-05 10:00 to 2027-03-05 12:00 (IST)").contains("https://quiz.example/my-exams");
        assertThat(subject).contains(title);

        // unpublish and publish again: the dedupe key keeps it to one email per student
        post(admin, "/api/org/quizzes/" + quiz + "/unpublish", null, 200);
        post(admin, "/api/org/quizzes/" + quiz + "/publish", null, 200);
        assertThat(count("select count(*) from email_outbox where dedupe_key like ?", "assign:" + assignmentId + ":%")).isEqualTo(2);

        // assigning a student to a published quiz queues immediately
        JsonNode one = post(admin, "/api/org/quizzes/" + quiz + "/assignments", Map.of("userIds", List.of(direct.userId())), 200);
        long directAssignment = one.at("/created/0/id").asLong();
        assertThat(count("select count(*) from email_outbox where dedupe_key = ? and to_address = ?", "assign:" + directAssignment + ":" + direct.userId(), direct.email())).isEqualTo(1);
        // the same target again changes nothing
        post(admin, "/api/org/quizzes/" + quiz + "/assignments", Map.of("userIds", List.of(direct.userId())), 200);
        assertThat(count("select count(*) from email_outbox where dedupe_key like ?", "assign:" + directAssignment + ":%")).isEqualTo(1);
    }

    // ------------------------------------------------------------------ 4. the old exam endpoints: window, attempts, engine

    @Test
    void oldExamEndpointsEnforceTheExamWindow() throws Exception {
        Person student = registerUser();
        long quiz = publishedQuiz(adminToken, "Window " + uniq("q"));
        long qid = jdbc.queryForObject("select question_id from quiz_question where quiz_id = ?", Long.class, quiz);
        String questions = "/api/question/?quizId=" + quiz, submit = "/api/quizResult/submit?quizId=" + quiz;

        // open: no window
        assertThat(get(student.token(), questions, 200)).hasSize(1);
        post(student.token(), submit, Map.of(), 200);

        // not open yet: start and submit are 409, the single question does not leak, the quiz is not listed but can be looked at
        window(quiz, Instant.now().plus(Duration.ofHours(1)), Instant.now().plus(Duration.ofHours(2)));
        assertThat(code(get(student.token(), questions, 409))).isEqualTo("EXAM_NOT_OPEN");
        assertThat(code(post(student.token(), submit, Map.of(), 409))).isEqualTo("EXAM_NOT_OPEN");
        assertThat(code(get(student.token(), "/api/question/" + qid, 409))).isEqualTo("EXAM_NOT_OPEN");
        get(student.token(), "/api/quiz/" + quiz, 200);
        List<Long> listed = new ArrayList<>();
        get(student.token(), "/api/quiz/", 200).forEach(n -> listed.add(n.get("quizId").asLong()));
        assertThat(listed).doesNotContain(quiz);
        // the admin (staff) is never blocked by the window
        assertThat(get(adminToken, questions, 200)).hasSize(1);

        // open now: listed again
        window(quiz, Instant.now().minus(Duration.ofHours(1)), Instant.now().plus(Duration.ofHours(1)));
        assertThat(get(student.token(), questions, 200)).hasSize(1);
        listed.clear();
        get(student.token(), "/api/quiz/", 200).forEach(n -> listed.add(n.get("quizId").asLong()));
        assertThat(listed).contains(quiz);

        // closed: start refused; a submit shortly after the end still counts (duration 20 minutes of grace), a late one does not
        window(quiz, Instant.now().minus(Duration.ofHours(2)), Instant.now().minus(Duration.ofMinutes(5)));
        assertThat(code(get(student.token(), questions, 409))).isEqualTo("EXAM_CLOSED");
        post(student.token(), submit, Map.of(), 200);
        window(quiz, Instant.now().minus(Duration.ofHours(3)), Instant.now().minus(Duration.ofHours(2)));
        assertThat(code(post(student.token(), submit, Map.of(), 409))).isEqualTo("EXAM_CLOSED");
        assertThat(code(get(student.token(), "/api/question/" + qid, 409))).isEqualTo("EXAM_CLOSED");
    }

    @Test
    void oldExamEndpointsEnforceTheAttemptLimit() throws Exception {
        Person student = registerUser(), other = registerUser();
        long quiz = readyQuiz(adminToken, "Attempts " + uniq("q"));
        Map<String, Object> edit = quizBody("Attempts " + uniq("q"));
        edit.put("maxAttempts", 2);
        put(adminToken, "/api/org/quizzes/" + quiz, edit, 200);
        post(adminToken, "/api/org/quizzes/" + quiz + "/publish", null, 200);
        String questions = "/api/question/?quizId=" + quiz, submit = "/api/quizResult/submit?quizId=" + quiz;

        post(student.token(), submit, Map.of(), 200);
        get(student.token(), questions, 200);
        post(student.token(), submit, Map.of(), 200);
        JsonNode e = get(student.token(), questions, 409);
        assertThat(code(e)).isEqualTo("ATTEMPTS_EXHAUSTED");
        assertThat(e.at("/error/data/attemptsUsed").asText()).isEqualTo("2");
        assertThat(code(post(student.token(), submit, Map.of(), 409))).isEqualTo("ATTEMPTS_EXHAUSTED");
        assertThat(count("select count(*) from quiz_results where quiz_quiz_id = ?", quiz)).isEqualTo(2);
        // attempts are per student; staff are exempt
        get(other.token(), questions, 200);
        post(other.token(), submit, Map.of(), 200);
        get(adminToken, questions, 200);
    }

    @Test
    void quizzesWithOtherQuestionTypesNeedTheExamEngine() throws Exception {
        Person student = registerUser();
        long quiz = readyQuiz(adminToken, "Engine " + uniq("q"));
        post(adminToken, "/api/org/quizzes/" + quiz + "/questions/new", Map.of("type", "MULTIPLE_CHOICE", "content", "Pick all " + uniq("x"), "options", List.of(
                Map.of("text", "A", "correct", true), Map.of("text", "B", "correct", true), Map.of("text", "C", "correct", false))), 200);
        post(adminToken, "/api/org/quizzes/" + quiz + "/publish", null, 200);
        assertThat(code(get(student.token(), "/api/question/?quizId=" + quiz, 409))).isEqualTo("REQUIRES_EXAM_ENGINE");
        assertThat(code(post(student.token(), "/api/quizResult/submit?quizId=" + quiz, Map.of(), 409))).isEqualTo("REQUIRES_EXAM_ENGINE");
        assertThat(count("select count(*) from quiz_results where quiz_quiz_id = ?", quiz)).isZero();
        // listed and viewable (the page shows "opens with the new exam engine"), and the admin's legacy view still works
        get(student.token(), "/api/quiz/" + quiz, 200);
        assertThat(get(adminToken, "/api/question/?quizId=" + quiz, 200)).hasSize(1);
        JsonNode card = examCard(student.token(), quiz);
        // the exam engine takes every question type, so the card is startable; only the old endpoints keep refusing
        assertThat(card.get("engineRequired").asBoolean()).isTrue();
        assertThat(card.get("canStart").asBoolean()).isTrue();
        assertThat(card.get("blockedReason").isNull()).isTrue();
        assertThat(card.get("inProgressAttemptId").isNull()).isTrue();
    }

    @Test
    void anotherCollegesQuizIsA404AndAssignedStudentsTakeCollegeQuizzesThroughTheOldPath() throws Exception {
        College a = newCollege(), b = newCollege();
        long deptA = newDept(a), deptA2 = newDept(a);
        Member assigned = memberIn(a, "STUDENT", deptA), unassigned = memberIn(a, "STUDENT", deptA2), outsider = memberIn(b, "STUDENT", newDept(b));
        long quiz = readyQuiz(a.admin().token(), "College take " + uniq("q"));
        assignDepartment(a.admin().token(), quiz, deptA);
        post(a.admin().token(), "/api/org/quizzes/" + quiz + "/publish", null, 200);
        String questions = "/api/question/?quizId=" + quiz, submit = "/api/quizResult/submit?quizId=" + quiz;

        assertThat(get(assigned.token(), questions, 200)).hasSize(1);
        assertThat(get(assigned.token(), questions, 200).get(0).has("answer")).isFalse();
        post(assigned.token(), submit, Map.of(), 200);
        for (Member m : List.of(unassigned, outsider)) {
            get(m.token(), questions, 404);
            post(m.token(), submit, Map.of(), 404);
            get(m.token(), "/api/quiz/" + quiz, 404);
        }
        // a quiz id that does not exist reads the same
        get(assigned.token(), "/api/question/?quizId=999999999", 404);
        // the legacy catalogue list stays the platform catalogue
        List<Long> listed = new ArrayList<>();
        get(assigned.token(), "/api/quiz/", 200).forEach(n -> listed.add(n.get("quizId").asLong()));
        assertThat(listed).doesNotContain(quiz);
        // the platform admin cannot change a college quiz through the old admin endpoints
        send(HttpMethod.DELETE, adminToken, "/api/quiz/" + quiz, null, 404);
        long cat = post(adminToken, "/api/category/", Map.of("title", uniq("c")), 200).get("catId").asLong();
        put(adminToken, "/api/quiz/" + quiz, Map.of("title", "x", "isActive", false, "category", Map.of("catId", cat)), 404);
    }

    // ------------------------------------------------------------------ 5. My exams

    @Test
    void myExamsListsAssignedAndPlatformQuizzesByWindowState() throws Exception {
        College a = newCollege(), b = newCollege();
        long deptA = newDept(a), deptA2 = newDept(a);
        Member student = memberIn(a, "STUDENT", deptA);
        Member classmateOfOther = memberIn(a, "STUDENT", deptA2);
        Member otherCollege = memberIn(b, "STUDENT", newDept(b));
        Person plain = registerUser();
        String admin = a.admin().token();

        long available = publishedQuiz(admin, "Available " + uniq("q"));
        long upcoming = publishedQuiz(admin, "Upcoming " + uniq("q"));
        long closed = publishedQuiz(admin, "Closed " + uniq("q"));
        long viaUser = publishedQuiz(admin, "Direct " + uniq("q"));
        long hidden = publishedQuiz(admin, "Unassigned " + uniq("q"));
        long draft = readyQuiz(admin, "Draft " + uniq("q"));
        long archived = publishedQuiz(admin, "Archived " + uniq("q"));
        long limited = publishedQuiz(admin, "Limited " + uniq("q"));
        for (long q : List.of(available, upcoming, closed, draft, archived, limited)) assignDepartment(admin, q, deptA);
        post(admin, "/api/org/quizzes/" + viaUser + "/assignments", Map.of("userIds", List.of(student.userId())), 200);
        post(admin, "/api/org/quizzes/" + archived + "/archive", null, 200);
        window(upcoming, Instant.now().plus(Duration.ofDays(1)), Instant.now().plus(Duration.ofDays(2)));
        window(closed, Instant.now().minus(Duration.ofDays(2)), Instant.now().minus(Duration.ofDays(1)));
        jdbc.update("update quizzes set max_attempts = 1 where quiz_id = ?", limited);
        post(student.token(), "/api/quizResult/submit?quizId=" + limited, Map.of(), 200); // one attempt used (through the old endpoint, now run by the engine)
        long platform = publishedQuiz(adminToken, "Platform exam " + uniq("q"));
        long platformPrivate = readyQuiz(adminToken, "Platform private " + uniq("q"));

        List<Long> mine = allExamIds(student.token(), "");
        assertThat(mine).contains(available, upcoming, closed, viaUser, limited, platform)
                .doesNotContain(hidden, draft, archived, platformPrivate);
        assertThat(allExamIds(student.token(), "state=AVAILABLE")).contains(available, viaUser, limited, platform).doesNotContain(upcoming, closed);
        assertThat(allExamIds(student.token(), "state=UPCOMING")).contains(upcoming).doesNotContain(available, closed, platform);
        assertThat(allExamIds(student.token(), "state=CLOSED")).contains(closed).doesNotContain(available, upcoming);

        // card fields
        JsonNode card = examCard(student.token(), available);
        assertThat(card.get("title").asText()).startsWith("Available");
        assertThat(card.get("questionCount").asInt()).isEqualTo(1);
        assertThat(card.get("totalMarks").decimalValue()).isEqualByComparingTo("5");
        assertThat(card.get("durationMinutes").asInt()).isEqualTo(20);
        assertThat(card.get("state").asText()).isEqualTo("AVAILABLE");
        assertThat(card.get("canStart").asBoolean()).isTrue();
        assertThat(card.get("engineRequired").asBoolean()).isFalse();
        assertThat(card.get("attemptsUsed").asLong()).isZero();
        assertThat(card.get("ownerName").asText()).startsWith("Quiz College");
        assertThat(card.get("source").asText()).isEqualTo("ASSIGNED");
        assertThat(examCard(student.token(), platform).get("source").asText()).isEqualTo("PLATFORM");
        assertThat(examCard(student.token(), upcoming).get("blockedReason").asText()).isEqualTo("EXAM_NOT_OPEN");
        assertThat(examCard(student.token(), upcoming).get("canStart").asBoolean()).isFalse();
        assertThat(examCard(student.token(), closed).get("blockedReason").asText()).isEqualTo("EXAM_CLOSED");
        JsonNode lim = examCard(student.token(), limited);
        assertThat(lim.get("attemptsUsed").asLong()).isEqualTo(1);
        assertThat(lim.get("maxAttempts").asInt()).isEqualTo(1);
        assertThat(lim.get("blockedReason").asText()).isEqualTo("ATTEMPTS_EXHAUSTED");

        // other people see only their own: a student of the other department, another college, a user without a college
        assertThat(allExamIds(classmateOfOther.token(), "")).contains(platform).doesNotContain(available, upcoming, viaUser, limited);
        assertThat(allExamIds(otherCollege.token(), "")).contains(platform).doesNotContain(available, upcoming, closed, viaUser);
        assertThat(allExamIds(plain.token(), "")).contains(platform).doesNotContain(available, closed);

        // cursor paging walks the same list without repeats
        List<Long> walked = new ArrayList<>();
        Long cursor = null;
        int pages = 0;
        do {
            JsonNode page = get(student.token(), "/api/me/exams?limit=2" + (cursor == null ? "" : "&cursor=" + cursor), 200);
            assertThat(page.get("items").size()).isLessThanOrEqualTo(2);
            walked.addAll(ids(page));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asLong();
            pages++;
        } while (cursor != null);
        assertThat(walked).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(mine);
        assertThat(pages).isGreaterThan(1);

        // errors: anonymous 401, unknown state and bad limit 400; staff may look too (their own list)
        get(null, "/api/me/exams", 401);
        get(student.token(), "/api/me/exams?state=SOON", 400);
        get(student.token(), "/api/me/exams?limit=101", 400);
        get(admin, "/api/me/exams", 200);
    }
}
