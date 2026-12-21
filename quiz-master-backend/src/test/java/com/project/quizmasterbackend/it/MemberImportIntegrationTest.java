package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.email.HourlyTask;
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
 * Piece 4b on the real PostgreSQL schema "it_test" with real JWTs: CSV preview, commit, one-time credentials, tenant
 * isolation, role checks, cancel, expiry by the hourly task, and bulk member actions.
 */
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
class MemberImportIntegrationTest {

    static final String PW = "Passw0rd!2026";
    static final String HEADER = "role,first_name,last_name,email,username,departments,registration_no,phone\n";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired List<HourlyTask> hourlyTasks;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    final AtomicInteger seq = new AtomicInteger();
    String platformAdmin;
    String adminToken;

    record College(long id, String name, String adminUser, String adminEmail, String adminToken) {}
    record Person(long membershipId, String username, String email, String token) {}
    record Dept(long id, String name, String code) {}

    @BeforeAll
    void createPlatformAdmin() throws Exception {
        platformAdmin = uniq("padmin");
        User u = new User();
        u.setUsername(platformAdmin);
        u.setEmail(platformAdmin + "@example.test");
        u.setFirstName("Platform");
        u.setPassword(encoder.encode(PW));
        u.setActive(true);
        Set<Role> r = new HashSet<>();
        r.add(roles.findById("ADMIN").orElseThrow());
        u.setRoles(r);
        users.save(u);
        adminToken = token(platformAdmin);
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

    MockHttpServletResponse raw(String token, String url) throws Exception {
        MockHttpServletRequestBuilder b = request(HttpMethod.GET, url);
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mvc.perform(b).andReturn().getResponse();
    }

    MockHttpServletResponse upload(String token, byte[] content) throws Exception {
        var b = multipart("/api/org/imports").file(new MockMultipartFile("file", "members.csv", "text/csv", content));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mvc.perform(b).andReturn().getResponse();
    }

    JsonNode uploadOk(String token, String csv) throws Exception {
        MockHttpServletResponse res = upload(token, csv.getBytes(StandardCharsets.UTF_8));
        assertThat(res.getStatus()).as(res.getContentAsString(StandardCharsets.UTF_8)).isEqualTo(200);
        return json.readTree(res.getContentAsString(StandardCharsets.UTF_8));
    }

    JsonNode login(String identifier, String password) throws Exception {
        return post(null, "/api/login", Map.of("username", identifier, "password", password), 200);
    }

    String token(String identifier) throws Exception {
        return login(identifier, PW).get("jwtToken").asText();
    }

    String errorCode(JsonNode body) {
        return body.path("error").path("code").asText();
    }

    College newCollege(String label) throws Exception {
        String name = label + " College " + uniq("n");
        String user = uniq("cadm");
        String email = user + "@example.test";
        JsonNode created = post(adminToken, "/api/admin/organisations", Map.of("name", name, "contactEmail", "c@example.test",
                "contactPhone", "0123456789", "address", "Main road",
                "collegeAdmin", Map.of("firstName", "Cora", "lastName", "Admin", "email", email, "username", user)), 200);
        String temp = created.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return new College(created.at("/organisation/id").asLong(), name, user, email, token(user));
    }

    Dept newDept(String tok, String label) throws Exception {
        String name = label + " " + uniq("d");
        JsonNode d = post(tok, "/api/org/departments", Map.of("name", name), 200);
        return new Dept(d.get("id").asLong(), name, d.get("joinCode").asText());
    }

    Person newMember(String adminTok, String role, List<Long> depts, String regNo) throws Exception {
        String user = uniq(role.toLowerCase().substring(0, 3));
        String email = user + "@example.test";
        Map<String, Object> body = new HashMap<>(Map.of("firstName", "Pat", "lastName", role, "email", email,
                "username", user, "role", role, "departmentIds", depts));
        if (regNo != null) body.put("registrationNo", regNo);
        JsonNode r = post(adminTok, "/api/org/members", body, 200);
        String temp = r.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return new Person(r.at("/member/membershipId").asLong(), user, email, token(user));
    }

    static String line(String role, String first, String last, String email, String username, String depts, String reg) {
        return String.join(",", role, first, last, email, username, depts, reg, "") + "\n";
    }

    /** Parses a small CSV (no quoted line breaks) into rows of cells. */
    static List<String[]> csv(MockHttpServletResponse res) throws Exception {
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        List<String[]> out = new ArrayList<>();
        for (String l : text.split("\r\n")) if (!l.isEmpty()) out.add(l.split(",", -1));
        return out;
    }

    long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    void runExpiryTask() {
        hourlyTasks.stream().filter(t -> t.name().equals("member-import-expiry")).findFirst().orElseThrow().run();
    }

    // ------------------------------------------------------------------ full flow

    @Test
    void previewCommitCredentialsOnce() throws Exception {
        College a = newCollege("ImpA"), b = newCollege("ImpB");
        Dept maths = newDept(a.adminToken(), "Maths"), physics = newDept(a.adminToken(), "Physics");
        Person bTeacher = newMember(b.adminToken(), "TEACHER", List.of(newDept(b.adminToken(), "BDept").id()), null);
        Person aStudent = newMember(a.adminToken(), "STUDENT", List.of(maths.id()), "EXIST-" + run);

        String newTeacherEmail = uniq("nt") + "@example.test", studentEmail = uniq("ns") + "@example.test";
        String studentUser = uniq("pupil");
        String csv = HEADER
                + line("TEACHER", "Tina", "T", newTeacherEmail, "", maths.name() + ";" + physics.name(), "")                // 2 VALID
                + line("STUDENT", "Sam", "S", studentEmail, studentUser, maths.name(), "REG-" + run + "-1")                  // 3 VALID
                + line("STUDENT", "Bad", "Dept", uniq("bd") + "@example.test", "", "Nowhere", "REG-" + run + "-2")           // 4 ERROR
                + line("STUDENT", "Dup", "Reg", uniq("dr") + "@example.test", "", maths.name(), "REG-" + run + "-1")         // 5 ERROR
                + line("TEACHER", "Existing", "Person", bTeacher.email(), "", maths.name(), "")                              // 6 EXISTING_USER
                + line("STUDENT", "Bad", "Email", "not-an-email", "", maths.name(), "REG-" + run + "-3")                     // 7 ERROR
                + line("TEACHER", "Root", "Admin", platformAdmin + "@example.test", "", maths.name(), "")                    // 8 ERROR
                + line("STUDENT", "Already", "Here", aStudent.email(), "", maths.name(), "REG-" + run + "-4");               // 9 ERROR (has STUDENT role)
        JsonNode summary = uploadOk(a.adminToken(), csv);
        long id = summary.get("id").asLong();
        assertThat(summary.get("status").asText()).isEqualTo("PREVIEWED");
        assertThat(summary.get("totalRows").asInt()).isEqualTo(8);
        assertThat(summary.get("validRows").asInt()).isEqualTo(2);
        assertThat(summary.get("existingUserRows").asInt()).isEqualTo(1);
        assertThat(summary.get("errorRows").asInt()).isEqualTo(5);
        assertThat(summary.get("credentialsAvailable").asBoolean()).isFalse();
        assertThat(summary.get("expiresAt").asText()).isNotBlank();

        // nothing exists yet
        assertThat(users.existsByEmail(newTeacherEmail)).isFalse();
        assertThat(count("select count(*) from email_outbox where dedupe_key like ?", "invite:" + id + ":%")).isZero();

        // rows: file order, cursor paging, outcome filter
        JsonNode p1 = get(a.adminToken(), "/api/org/imports/" + id + "/rows?limit=3", 200);
        assertThat(p1.get("items")).hasSize(3);
        assertThat(p1.at("/items/0/rowNo").asInt()).isEqualTo(2);
        assertThat(p1.at("/items/0/outcome").asText()).isEqualTo("VALID");
        assertThat(p1.at("/items/0/username").asText()).isEqualTo(newTeacherEmail.substring(0, newTeacherEmail.indexOf('@')).toLowerCase());
        assertThat(p1.at("/items/2/errors/departments").asText()).contains("unknown department");
        JsonNode p2 = get(a.adminToken(), "/api/org/imports/" + id + "/rows?limit=3&cursor=" + p1.get("nextCursor").asLong(), 200);
        assertThat(p2.at("/items/0/rowNo").asInt()).isEqualTo(5);
        JsonNode p3 = get(a.adminToken(), "/api/org/imports/" + id + "/rows?limit=3&cursor=" + p2.get("nextCursor").asLong(), 200);
        assertThat(p3.get("items")).hasSize(2);
        assertThat(p3.get("nextCursor").isNull()).isTrue();
        JsonNode onlyErrors = get(a.adminToken(), "/api/org/imports/" + id + "/rows?outcome=ERROR", 200);
        assertThat(onlyErrors.get("items")).hasSize(5);
        get(a.adminToken(), "/api/org/imports/" + id + "/rows?limit=101", 400);

        // errors.csv
        MockHttpServletResponse errs = raw(a.adminToken(), "/api/org/imports/" + id + "/errors.csv");
        assertThat(errs.getStatus()).isEqualTo(200);
        assertThat(errs.getHeader("Content-Disposition")).contains("attachment");
        assertThat(errs.getHeader("Cache-Control")).contains("no-store");
        List<String[]> errRows = csv(errs);
        assertThat(errRows).hasSize(6);
        assertThat(String.join(",", errRows.get(0))).isEqualTo("role,first_name,last_name,email,username,departments,registration_no,phone,errors");
        assertThat(errs.getContentAsString(StandardCharsets.UTF_8)).contains("unknown department").contains("platform admin").contains("already has the STUDENT role");

        // history + get
        assertThat(get(a.adminToken(), "/api/org/imports", 200).get("items").get(0).get("id").asLong()).isEqualTo(id);
        assertThat(get(a.adminToken(), "/api/org/imports/" + id, 200).get("createdByName").asText()).isNotBlank();

        // another college and the wrong roles
        for (String url : List.of("/api/org/imports/" + id, "/api/org/imports/" + id + "/rows", "/api/org/imports/" + id + "/errors.csv",
                "/api/org/imports/" + id + "/credentials.csv")) {
            assertThat(raw(b.adminToken(), url).getStatus()).as(url).isEqualTo(404);
        }
        post(b.adminToken(), "/api/org/imports/" + id + "/commit", null, 404);
        post(b.adminToken(), "/api/org/imports/" + id + "/cancel", null, 404);
        assertThat(get(b.adminToken(), "/api/org/imports", 200).get("items")).isEmpty();
        Person teacher = newMember(a.adminToken(), "TEACHER", List.of(maths.id()), null);
        for (String tok : List.of(teacher.token(), aStudent.token())) {
            assertThat(raw(tok, "/api/org/imports/template").getStatus()).isEqualTo(403);
            assertThat(upload(tok, csv.getBytes(StandardCharsets.UTF_8)).getStatus()).isEqualTo(403);
            get(tok, "/api/org/imports", 403);
            get(tok, "/api/org/imports/" + id, 403);
            post(tok, "/api/org/imports/" + id + "/commit", null, 403);
            assertThat(raw(tok, "/api/org/imports/" + id + "/credentials.csv").getStatus()).isEqualTo(403);
            post(tok, "/api/org/members/bulk", Map.of("action", "APPROVE", "membershipIds", List.of(1)), 403);
        }
        assertThat(raw(null, "/api/org/imports").getStatus()).isEqualTo(401);
        assertThat(raw(adminToken, "/api/org/imports").getStatus()).isEqualTo(403); // platform admin has no college role

        // commit
        JsonNode done = post(a.adminToken(), "/api/org/imports/" + id + "/commit", null, 200);
        assertThat(done.get("status").asText()).isEqualTo("IMPORTED");
        assertThat(done.get("createdCount").asInt()).isEqualTo(2);
        assertThat(done.get("addedCount").asInt()).isEqualTo(1);
        assertThat(done.get("skippedCount").asInt()).isEqualTo(5);
        assertThat(done.get("credentialsAvailable").asBoolean()).isTrue();
        post(a.adminToken(), "/api/org/imports/" + id + "/commit", null, 409);
        post(a.adminToken(), "/api/org/imports/" + id + "/cancel", null, 409);

        User tina = users.findByEmail(newTeacherEmail);
        assertThat(tina).isNotNull();
        assertThat(tina.isMustChangePassword()).isTrue();
        assertThat(users.findByEmail(studentEmail).getUsername()).isEqualTo(studentUser);
        JsonNode members = get(a.adminToken(), "/api/org/members?q=" + tina.getUsername(), 200);
        assertThat(members.at("/items/0/status").asText()).isEqualTo("ACTIVE");
        assertThat(members.at("/items/0/departments")).hasSize(2);
        JsonNode existingMember = get(a.adminToken(), "/api/org/members?q=" + bTeacher.username(), 200);
        assertThat(existingMember.at("/items/0/role").asText()).isEqualTo("TEACHER");
        assertThat(existingMember.at("/items/0/status").asText()).isEqualTo("ACTIVE");
        // the existing user keeps their own password
        assertThat(login(bTeacher.username(), PW).get("mustChangePassword").asBoolean()).isFalse();
        assertThat(get(a.adminToken(), "/api/org/imports/" + id + "/rows?outcome=VALID", 200).at("/items/0/result").asText()).isEqualTo("CREATED");

        // invitation emails: 3 invites + 1 summary, none with a password
        assertThat(count("select count(*) from email_outbox where dedupe_key like ? and template = 'member-invite' and status = 'QUEUED'", "invite:" + id + ":%")).isEqualTo(3);
        assertThat(count("select count(*) from email_outbox where dedupe_key = ? and to_address = ?", "import-finished:" + id, a.adminEmail())).isEqualTo(1);
        assertThat(count("select count(*) from email_outbox where dedupe_key like ? and organisation_id = ?", "invite:" + id + ":%", a.id())).isEqualTo(3);
        String body = jdbc.queryForObject("select body_text from email_outbox where dedupe_key = ?", String.class, "invite:" + id + ":2");
        assertThat(body).contains(tina.getUsername()).contains("/login");
        String finished = jdbc.queryForObject("select body_text from email_outbox where dedupe_key = ?", String.class, "import-finished:" + id);
        assertThat(finished).contains("/college/imports/" + id).contains("New accounts created: 2");

        // credentials: once
        assertThat(count("select count(*) from member_import_credential where import_id = ?", id)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select password_enc from member_import_credential where import_id = ? order by row_no limit 1", String.class, id))
                .doesNotContain("Passw").hasSizeGreaterThan(30);
        MockHttpServletResponse creds = raw(a.adminToken(), "/api/org/imports/" + id + "/credentials.csv");
        assertThat(creds.getStatus()).isEqualTo(200);
        assertThat(creds.getHeader("Cache-Control")).contains("no-store");
        assertThat(creds.getHeader("Content-Disposition")).contains("attachment");
        List<String[]> credRows = csv(creds);
        assertThat(String.join(",", credRows.get(0))).isEqualTo("username,email,temporary_password");
        assertThat(credRows).hasSize(3);
        for (String[] c : credRows.subList(1, 3)) {
            assertThat(c[2]).matches("[A-Za-z0-9]{16}");
            JsonNode l = login(c[0], c[2]);
            assertThat(l.get("mustChangePassword").asBoolean()).isTrue();
            assertThat(count("select count(*) from email_outbox where body_text like ? or body_html like ?", "%" + c[2] + "%", "%" + c[2] + "%")).isZero();
        }
        assertThat(count("select count(*) from member_import_credential where import_id = ?", id)).isZero();
        JsonNode gone = get(a.adminToken(), "/api/org/imports/" + id + "/credentials.csv", 410);
        assertThat(errorCode(gone)).isEqualTo("CREDENTIALS_ALREADY_DOWNLOADED");
        assertThat(get(a.adminToken(), "/api/org/imports/" + id, 200).get("credentialsState").asText()).isEqualTo("DOWNLOADED");

        // audit
        JsonNode audit = get(a.adminToken(), "/api/org/audit-log?limit=50", 200);
        List<String> actions = new ArrayList<>();
        audit.get("items").forEach(i -> actions.add(i.get("action").asText()));
        assertThat(actions).contains("MEMBERS_IMPORTED", "IMPORT_CREDENTIALS_DOWNLOADED");
        assertThat(audit.toString()).contains("created=2, added=1, skipped=5").doesNotContain(credRows.get(1)[2]);
    }

    @Test
    void templateAndFileProblems() throws Exception {
        College a = newCollege("File");
        MockHttpServletResponse t = raw(a.adminToken(), "/api/org/imports/template");
        assertThat(t.getStatus()).isEqualTo(200);
        List<String[]> rows = csv(t);
        assertThat(rows).hasSize(3);
        assertThat(String.join(",", rows.get(0))).isEqualTo("role,first_name,last_name,email,username,departments,registration_no,phone");

        // missing column, empty file, too many rows, too big, no file part
        assertThat(upload(a.adminToken(), "role,first_name\nTEACHER,A\n".getBytes(StandardCharsets.UTF_8)).getStatus()).isEqualTo(400);
        assertThat(upload(a.adminToken(), new byte[0]).getStatus()).isEqualTo(400);
        StringBuilder many = new StringBuilder(HEADER);
        for (int i = 0; i < 1001; i++) many.append(line("STUDENT", "A", "B", "m" + i + "@example.test", "", "X", "R" + i));
        MockHttpServletResponse tooMany = upload(a.adminToken(), many.toString().getBytes(StandardCharsets.UTF_8));
        assertThat(tooMany.getStatus()).isEqualTo(400);
        assertThat(json.readTree(tooMany.getContentAsString(StandardCharsets.UTF_8)).at("/error/fields/file").asText()).contains("1000");
        assertThat(upload(a.adminToken(), new byte[1024 * 1024 + 1]).getStatus()).isEqualTo(400);
        var noPart = mvc.perform(multipart("/api/org/imports").header("Authorization", "Bearer " + a.adminToken())).andReturn().getResponse();
        assertThat(noPart.getStatus()).isEqualTo(400);
        assertThat(noPart.getContentAsString(StandardCharsets.UTF_8)).contains("CSV");

        // a BOM and Windows line endings are fine; a file with only bad rows previews and cannot make credentials
        String bom = "\uFEFF" + HEADER.replace("\n", "\r\n") + line("STUDENT", "A", "B", "x@example.test", "", "Nowhere", "R1").replace("\n", "\r\n");
        JsonNode s = uploadOk(a.adminToken(), bom);
        assertThat(s.get("errorRows").asInt()).isEqualTo(1);
        long id = s.get("id").asLong();
        JsonNode committed = post(a.adminToken(), "/api/org/imports/" + id + "/commit", null, 200);
        assertThat(committed.get("createdCount").asInt()).isZero();
        assertThat(committed.get("credentialsAvailable").asBoolean()).isFalse();
        get(a.adminToken(), "/api/org/imports/" + id + "/credentials.csv", 409);
    }

    @Test
    void rowsThatBecomeInvalidBeforeCommitAreSkipped() throws Exception {
        College a = newCollege("Late");
        Dept maths = newDept(a.adminToken(), "Maths");
        String e1 = uniq("l1") + "@example.test", e2 = uniq("l2") + "@example.test";
        long id = uploadOk(a.adminToken(), HEADER
                + line("STUDENT", "One", "A", e1, "", maths.name(), "LATE-" + run + "-1")
                + line("STUDENT", "Two", "B", e2, "", maths.name(), "LATE-" + run + "-2")).get("id").asLong();
        // meanwhile the first registration number is taken by someone else
        newMember(a.adminToken(), "STUDENT", List.of(maths.id()), "LATE-" + run + "-1");
        JsonNode done = post(a.adminToken(), "/api/org/imports/" + id + "/commit", null, 200);
        assertThat(done.get("createdCount").asInt()).isEqualTo(1);
        assertThat(done.get("skippedCount").asInt()).isEqualTo(1);
        assertThat(users.existsByEmail(e1)).isFalse();
        assertThat(users.existsByEmail(e2)).isTrue();
        JsonNode first = get(a.adminToken(), "/api/org/imports/" + id + "/rows", 200).at("/items/0");
        assertThat(first.get("outcome").asText()).isEqualTo("ERROR");
        assertThat(first.get("result").asText()).isEqualTo("SKIPPED");
        assertThat(first.at("/errors/registration_no").asText()).contains("already used");
    }

    // ------------------------------------------------------------------ cancel and expiry

    @Test
    void cancelThenExpiryOfImportsAndCredentials() throws Exception {
        College a = newCollege("Exp");
        Dept maths = newDept(a.adminToken(), "Maths");

        // cancel
        long cancelled = uploadOk(a.adminToken(), HEADER + line("TEACHER", "C", "D", uniq("c") + "@example.test", "", maths.name(), "")).get("id").asLong();
        assertThat(post(a.adminToken(), "/api/org/imports/" + cancelled + "/cancel", null, 200).get("status").asText()).isEqualTo("CANCELLED");
        post(a.adminToken(), "/api/org/imports/" + cancelled + "/commit", null, 409);
        post(a.adminToken(), "/api/org/imports/" + cancelled + "/cancel", null, 409);
        get(a.adminToken(), "/api/org/imports/" + cancelled + "/credentials.csv", 409);
        assertThat(get(a.adminToken(), "/api/org/audit-log?limit=50", 200).toString()).contains("IMPORT_CANCELLED");

        // credentials older than 24 h are deleted by the hourly task
        long committed = uploadOk(a.adminToken(), HEADER + line("TEACHER", "E", "F", uniq("e") + "@example.test", "", maths.name(), "")).get("id").asLong();
        post(a.adminToken(), "/api/org/imports/" + committed + "/commit", null, 200);
        assertThat(count("select count(*) from member_import_credential where import_id = ?", committed)).isEqualTo(1);
        runExpiryTask();
        assertThat(count("select count(*) from member_import_credential where import_id = ?", committed)).as("not yet due").isEqualTo(1);
        jdbc.update("update member_import set credentials_expires_at = now() - interval '1 minute' where id = ?", committed);
        runExpiryTask();
        assertThat(count("select count(*) from member_import_credential where import_id = ?", committed)).isZero();
        assertThat(errorCode(get(a.adminToken(), "/api/org/imports/" + committed + "/credentials.csv", 410))).isEqualTo("CREDENTIALS_EXPIRED");
        assertThat(get(a.adminToken(), "/api/org/imports/" + committed, 200).get("credentialsState").asText()).isEqualTo("EXPIRED");

        // credentials past 24 h are refused even before the task runs
        long late = uploadOk(a.adminToken(), HEADER + line("TEACHER", "G", "H", uniq("g") + "@example.test", "", maths.name(), "")).get("id").asLong();
        post(a.adminToken(), "/api/org/imports/" + late + "/commit", null, 200);
        jdbc.update("update member_import set credentials_expires_at = now() - interval '1 minute' where id = ?", late);
        assertThat(errorCode(get(a.adminToken(), "/api/org/imports/" + late + "/credentials.csv", 410))).isEqualTo("CREDENTIALS_EXPIRED");

        // previewed imports older than 24 h expire
        long stale = uploadOk(a.adminToken(), HEADER + line("TEACHER", "I", "J", uniq("i") + "@example.test", "", maths.name(), "")).get("id").asLong();
        jdbc.update("update member_import set expires_at = now() - interval '1 minute' where id = ?", stale);
        post(a.adminToken(), "/api/org/imports/" + stale + "/commit", null, 409); // past its window even before the task runs
        runExpiryTask();
        assertThat(get(a.adminToken(), "/api/org/imports/" + stale, 200).get("status").asText()).isEqualTo("EXPIRED");
        post(a.adminToken(), "/api/org/imports/" + stale + "/commit", null, 409);
        post(a.adminToken(), "/api/org/imports/" + stale + "/cancel", null, 409);
        // a still-valid preview is untouched
        long fresh = uploadOk(a.adminToken(), HEADER + line("TEACHER", "K", "L", uniq("k") + "@example.test", "", maths.name(), "")).get("id").asLong();
        runExpiryTask();
        assertThat(get(a.adminToken(), "/api/org/imports/" + fresh, 200).get("status").asText()).isEqualTo("PREVIEWED");
    }

    // ------------------------------------------------------------------ bulk member actions

    @Test
    void bulkActionsWithMixedResults() throws Exception {
        College a = newCollege("Bulk"), b = newCollege("BulkOther");
        Dept maths = newDept(a.adminToken(), "Maths");
        Person admin2 = newMember(a.adminToken(), "COLLEGE_ADMIN", List.of(), null);
        Person activeTeacher = newMember(a.adminToken(), "TEACHER", List.of(maths.id()), null);
        Person otherCollegeTeacher = newMember(b.adminToken(), "TEACHER", List.of(newDept(b.adminToken(), "X").id()), null);

        // three pending students through the join code
        List<Long> pending = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            String u = uniq("pend");
            post(null, "/api/register", Map.of("firstName", "P", "lastName", "S", "username", u, "password", PW, "email", u + "@example.test",
                    "joinCode", maths.code(), "joinAs", "STUDENT", "registrationNo", "BULK-" + run + "-" + i), 200);
            pending.add(get(a.adminToken(), "/api/org/members?status=PENDING&q=" + u, 200).at("/items/0/membershipId").asLong());
        }

        JsonNode res = post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "APPROVE",
                "membershipIds", List.of(pending.get(0), pending.get(1), activeTeacher.membershipId(), otherCollegeTeacher.membershipId(), 987654321L, pending.get(0))), 200);
        assertThat(res.get("results")).hasSize(5); // the repeated id counts once
        assertThat(res.get("okCount").asInt()).isEqualTo(2);
        assertThat(res.get("failedCount").asInt()).isEqualTo(3);
        Map<Long, JsonNode> byId = new HashMap<>();
        res.get("results").forEach(r -> byId.put(r.get("membershipId").asLong(), r));
        assertThat(byId.get(pending.get(0)).get("ok").asBoolean()).isTrue();
        assertThat(byId.get(pending.get(1)).get("ok").asBoolean()).isTrue();
        assertThat(byId.get(activeTeacher.membershipId()).get("errorCode").asText()).isEqualTo("INVALID_TRANSITION");
        assertThat(byId.get(otherCollegeTeacher.membershipId()).get("errorCode").asText()).isEqualTo("NOT_FOUND");
        assertThat(byId.get(987654321L).get("errorCode").asText()).isEqualTo("NOT_FOUND");
        assertThat(get(a.adminToken(), "/api/org/members?status=ACTIVE&role=STUDENT", 200).get("items")).hasSize(2);
        // the other college's teacher is untouched
        assertThat(get(b.adminToken(), "/api/org/members?role=TEACHER", 200).at("/items/0/status").asText()).isEqualTo("ACTIVE");

        // reject the third pending one, suspend and reactivate the teacher
        assertThat(post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "REJECT", "membershipIds", List.of(pending.get(2)), "reason", "not enrolled"), 200)
                .get("okCount").asInt()).isEqualTo(1);
        post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "REJECT", "membershipIds", List.of(pending.get(2))), 200)
                .get("results").forEach(r -> assertThat(r.get("errorCode").asText()).isEqualTo("INVALID_TRANSITION"));
        assertThat(post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "SUSPEND", "membershipIds", List.of(activeTeacher.membershipId())), 200)
                .get("okCount").asInt()).isEqualTo(1);
        assertThat(post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "REACTIVATE", "membershipIds", List.of(activeTeacher.membershipId())), 200)
                .get("okCount").asInt()).isEqualTo(1);

        // guard rails: suspending both admins in one batch leaves the last one alone; suspending yourself is refused
        long admin1Membership = get(a.adminToken(), "/api/org/members?role=COLLEGE_ADMIN&q=" + a.adminUser(), 200).at("/items/0/membershipId").asLong();
        JsonNode both = post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "SUSPEND", "membershipIds", List.of(admin2.membershipId(), admin1Membership)), 200);
        assertThat(both.at("/results/0/ok").asBoolean()).isTrue();
        assertThat(both.at("/results/1/errorCode").asText()).isEqualTo("LAST_ADMIN");
        assertThat(post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "REACTIVATE", "membershipIds", List.of(admin2.membershipId())), 200)
                .get("okCount").asInt()).isEqualTo(1);
        JsonNode selfSuspend = post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "SUSPEND", "membershipIds", List.of(admin1Membership)), 200);
        assertThat(selfSuspend.at("/results/0/errorCode").asText()).isEqualTo("SELF_ACTION");

        // audit: one row per changed membership
        JsonNode audit = get(a.adminToken(), "/api/org/audit-log?limit=100", 200);
        long approved = 0, rejected = 0;
        for (JsonNode i : audit.get("items")) {
            if (i.get("action").asText().equals("MEMBER_APPROVED")) approved++;
            if (i.get("action").asText().equals("MEMBER_REJECTED")) rejected++;
        }
        assertThat(approved).isEqualTo(2);
        assertThat(rejected).isEqualTo(1);
        assertThat(audit.toString()).contains("bulk, reason=not enrolled");

        // request validation
        post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "APPROVE", "membershipIds", List.of()), 400);
        post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "DELETE", "membershipIds", List.of(1)), 400);
        List<Long> tooMany = new ArrayList<>();
        for (long i = 1; i <= 201; i++) tooMany.add(i);
        assertThat(post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "APPROVE", "membershipIds", tooMany), 400)
                .at("/error/fields/membershipIds").asText()).contains("200");
        assertThat(post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "APPROVE", "membershipIds", tooMany.subList(0, 200)), 200).get("results")).hasSize(200);
    }
}
