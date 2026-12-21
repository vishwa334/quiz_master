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

/** Piece 4f on the real PostgreSQL schema "it_test" with real JWTs: edit member details and remove from college. */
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
class MemberEditRemoveIntegrationTest {

    static final String PW = "Passw0rd!2026";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    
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

    long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    JsonNode put(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.PUT, tok, url, body, status); }

    Map<String, Object> edit(String first, String email, String phone, String reg) {
        Map<String, Object> m = new HashMap<>();
        m.put("firstName", first);
        m.put("lastName", "Edited");
        m.put("email", email);
        m.put("phone", phone);
        m.put("registrationNo", reg);
        return m;
    }

    String auditText(String adminTok) throws Exception {
        return get(adminTok, "/api/org/audit-log?limit=100", 200).toString();
    }

    // ------------------------------------------------------------------ edit

    @Test
    void editDetailsHappyPathDuplicatesAndAudit() throws Exception {
        College a = newCollege("Edit"), b = newCollege("EditOther");
        Dept maths = newDept(a.adminToken(), "Maths");
        Person s1 = newMember(a.adminToken(), "STUDENT", List.of(maths.id()), "ED-" + run + "-1");
        Person s2 = newMember(a.adminToken(), "STUDENT", List.of(maths.id()), "ED-" + run + "-2");
        Person teacher = newMember(a.adminToken(), "TEACHER", List.of(maths.id()), null);
        String url = "/api/org/members/" + s1.membershipId();

        JsonNode before = get(a.adminToken(), url, 200);
        assertThat(before.get("lockedFields")).isEmpty();
        assertThat(before.at("/member/registrationNo").asText()).isEqualTo("ED-" + run + "-1");

        String newEmail = uniq("newmail") + "@example.test";
        JsonNode ok = put(a.adminToken(), url, edit("Renamed", newEmail, "0987654321", "ED-" + run + "-1X"), 200);
        assertThat(ok.at("/member/firstName").asText()).isEqualTo("Renamed");
        assertThat(ok.at("/member/email").asText()).isEqualTo(newEmail);
        assertThat(ok.at("/member/registrationNo").asText()).isEqualTo("ED-" + run + "-1X");
        assertThat(ok.get("phone").asText()).isEqualTo("0987654321");
        assertThat(ok.get("lockedFields")).isEmpty();
        assertThat(users.findByEmail(newEmail).getFirstName()).isEqualTo("Renamed");
        // the person still signs in with the same username
        assertThat(login(s1.username(), PW).get("jwtToken").asText()).isNotBlank();

        // duplicates
        JsonNode dupMail = put(a.adminToken(), url, edit("Renamed", s2.email(), null, "ED-" + run + "-1X"), 409);
        assertThat(errorCode(dupMail)).isEqualTo("EMAIL_TAKEN");
        assertThat(dupMail.at("/error/data/email").asText()).isNotBlank();
        JsonNode dupReg = put(a.adminToken(), url, edit("Renamed", newEmail, null, ("ed-" + run + "-2").toUpperCase()), 409);
        assertThat(errorCode(dupReg)).isEqualTo("REGISTRATION_NO_TAKEN");
        // same case-insensitive value of its own is fine; student needs a registration number; bad email
        put(a.adminToken(), url, edit("Renamed", newEmail.toUpperCase(), null, ("ed-" + run + "-1x")), 200);
        put(a.adminToken(), url, edit("Renamed", newEmail, null, " "), 400);
        put(a.adminToken(), url, edit("Renamed", "not-an-email", null, "ED-" + run + "-1X"), 400);
        put(a.adminToken(), url, edit("", newEmail, null, "ED-" + run + "-1X"), 400);

        // teachers need no registration number
        put(a.adminToken(), "/api/org/members/" + teacher.membershipId(), edit("Tina", teacher.email(), null, null), 200);

        // roles and tenancy
        put(teacher.token(), url, edit("X", newEmail, null, "ED-" + run + "-1X"), 403);
        get(teacher.token(), url, 403);
        put(s1.token(), url, edit("X", newEmail, null, "ED-" + run + "-1X"), 403);
        put(null, url, edit("X", newEmail, null, "ED-" + run + "-1X"), 401);
        put(b.adminToken(), url, edit("X", newEmail, null, "ED-" + run + "-1X"), 404);
        get(b.adminToken(), url, 404);

        // audit: names only, never values
        String audit = auditText(a.adminToken());
        assertThat(audit).contains("MEMBER_UPDATED").contains("fields=registrationNo|firstName|lastName|email|phone");
        assertThat(audit).doesNotContain(newEmail).doesNotContain("0987654321").doesNotContain("Renamed");
    }

    @Test
    void sharedAccountsHaveLockedUserFields() throws Exception {
        College a = newCollege("Lock"), b = newCollege("LockOther");
        Dept ad = newDept(a.adminToken(), "A"), bd = newDept(b.adminToken(), "B");
        Person inA = newMember(a.adminToken(), "STUDENT", List.of(ad.id()), "LK-" + run);
        // the same person joins college B too
        post(b.adminToken(), "/api/org/members", Map.of("firstName", "Pat", "email", inA.email(), "role", "TEACHER",
                "departmentIds", List.of(bd.id())), 200);

        String url = "/api/org/members/" + inA.membershipId();
        JsonNode detail = get(a.adminToken(), url, 200);
        assertThat(detail.get("lockedFields")).hasSize(4);
        String originalFirst = users.findByEmail(inA.email()).getFirstName();
        JsonNode res = put(a.adminToken(), url, edit("Hacked", uniq("x") + "@example.test", "111", "LK-" + run + "-NEW"), 200);
        assertThat(res.get("lockedFields")).hasSize(4);
        assertThat(res.at("/member/registrationNo").asText()).isEqualTo("LK-" + run + "-NEW");
        assertThat(res.at("/member/firstName").asText()).isEqualTo(originalFirst);
        assertThat(users.findByEmail(inA.email()).getFirstName()).isEqualTo(originalFirst);
        assertThat(auditText(a.adminToken())).contains("fields=registrationNo").doesNotContain("fields=registrationNo|");
    }

    // ------------------------------------------------------------------ remove

    @Test
    void removeHidesKeepsHistoryAndGuards() throws Exception {
        College a = newCollege("Rm");
        Dept maths = newDept(a.adminToken(), "Maths");
        Person admin2 = newMember(a.adminToken(), "COLLEGE_ADMIN", List.of(), null);
        Person student = newMember(a.adminToken(), "STUDENT", List.of(maths.id()), "RM-" + run);
        Person teacher = newMember(a.adminToken(), "TEACHER", List.of(maths.id()), null);
        long admin1 = get(a.adminToken(), "/api/org/members?role=COLLEGE_ADMIN&q=" + a.adminUser(), 200).at("/items/0/membershipId").asLong();

        // guards
        assertThat(errorCode(post(a.adminToken(), "/api/org/members/" + admin1 + "/remove", Map.of(), 409))).isEqualTo("CONFLICT");
        post(teacher.token(), "/api/org/members/" + student.membershipId() + "/remove", Map.of(), 403);
        post(null, "/api/org/members/" + student.membershipId() + "/remove", Map.of(), 401);
        post(a.adminToken(), "/api/org/members/" + student.membershipId() + "/remove", Map.of("reason", "x".repeat(501)), 400);
        post(a.adminToken(), "/api/org/members/987654321/remove", Map.of(), 404);
        College other = newCollege("RmOther");
        post(other.adminToken(), "/api/org/members/" + student.membershipId() + "/remove", Map.of(), 404);

        // remove with and without a body
        JsonNode removed = post(a.adminToken(), "/api/org/members/" + student.membershipId() + "/remove", Map.of("reason", "left the college"), 200);
        assertThat(removed.get("status").asText()).isEqualTo("REMOVED");
        assertThat(post(a.adminToken(), "/api/org/members/" + teacher.membershipId() + "/remove", null, 200).get("status").asText()).isEqualTo("REMOVED");
        // terminal: no second remove, no edit, no approve
        post(a.adminToken(), "/api/org/members/" + student.membershipId() + "/remove", Map.of(), 409);
        post(a.adminToken(), "/api/org/members/" + student.membershipId() + "/reactivate", null, 409);
        assertThat(errorCode(put(a.adminToken(), "/api/org/members/" + student.membershipId(), edit("A", student.email(), null, "RM-" + run), 409))).isEqualTo("CONFLICT");

        // hidden by default, shown with the filter
        JsonNode all = get(a.adminToken(), "/api/org/members?limit=100", 200);
        for (JsonNode i : all.get("items")) assertThat(i.get("status").asText()).isNotEqualTo("REMOVED");
        assertThat(all.get("items")).hasSize(2); // two admins
        JsonNode onlyRemoved = get(a.adminToken(), "/api/org/members?status=REMOVED", 200);
        assertThat(onlyRemoved.get("items")).hasSize(2);

        // the person lost access to the college but the account and the membership row are kept
        assertThat(count("select count(*) from users where email = ?", student.email())).isEqualTo(1);
        assertThat(count("select count(*) from membership where id = ? and status = 'REMOVED'", student.membershipId())).isEqualTo(1);
        assertThat(get(student.token(), "/api/org/profile", 403)).isNotNull();

        // last admin and self
        post(a.adminToken(), "/api/org/members/" + admin2.membershipId() + "/remove", Map.of(), 200);
        assertThat(post(a.adminToken(), "/api/org/members/" + admin1 + "/remove", Map.of(), 409).at("/error/message").asText()).contains("last active college admin");

        String audit = auditText(a.adminToken());
        assertThat(audit).contains("MEMBER_REMOVED").contains("reason=left the college");
    }

    @Test
    void selfRemovalIsRefused() throws Exception {
        College a = newCollege("RmSelf");
        newMember(a.adminToken(), "COLLEGE_ADMIN", List.of(), null);
        long admin1 = get(a.adminToken(), "/api/org/members?role=COLLEGE_ADMIN&q=" + a.adminUser(), 200).at("/items/0/membershipId").asLong();
        // two active admins, so the last-admin guard does not fire: the self guard does
        assertThat(post(a.adminToken(), "/api/org/members/" + admin1 + "/remove", Map.of(), 409).at("/error/message").asText()).contains("your own");
    }

    @Test
    void addingTheSamePersonAgainReusesTheRemovedRow() throws Exception {
        College a = newCollege("ReAdd");
        Dept maths = newDept(a.adminToken(), "Maths"), physics = newDept(a.adminToken(), "Physics");
        Person student = newMember(a.adminToken(), "STUDENT", List.of(maths.id()), "RA-" + run);
        Person other = newMember(a.adminToken(), "STUDENT", List.of(maths.id()), "RA-" + run + "-O");
        post(a.adminToken(), "/api/org/members/" + student.membershipId() + "/remove", Map.of(), 200);

        // another person cannot take the reg no of a removed member; the same person gets it back
        post(a.adminToken(), "/api/org/members", Map.of("firstName", "New", "email", uniq("n") + "@example.test", "username", uniq("nn"),
                "role", "STUDENT", "departmentIds", List.of(maths.id()), "registrationNo", "RA-" + run), 409);
        Map<String, Object> again = new HashMap<>(Map.of("firstName", "Pat", "email", student.email(), "role", "STUDENT",
                "departmentIds", List.of(physics.id()), "registrationNo", "RA-" + run + "-NEW"));
        JsonNode res = post(a.adminToken(), "/api/org/members", again, 200);
        assertThat(res.at("/member/membershipId").asLong()).isEqualTo(student.membershipId());
        assertThat(res.at("/member/status").asText()).isEqualTo("ACTIVE");
        assertThat(res.at("/member/departments/0/id").asLong()).isEqualTo(physics.id());
        assertThat(res.at("/member/registrationNo").asText()).isEqualTo("RA-" + run + "-NEW");
        assertThat(res.path("temporaryPassword").isMissingNode() || res.get("temporaryPassword").isNull()).isTrue();
        assertThat(count("select count(*) from membership where user_id = (select user_id from users where email = ?) and role = 'STUDENT'", student.email())).isEqualTo(1);
        assertThat(get(a.adminToken(), "/api/org/members?role=STUDENT&limit=100", 200).get("items")).hasSize(2);
        // an active member still cannot be added twice
        post(a.adminToken(), "/api/org/members", again, 409);
        // the reg no of another active member is still refused when re-adding
        post(a.adminToken(), "/api/org/members/" + student.membershipId() + "/remove", Map.of(), 200);
        again.put("registrationNo", "RA-" + run + "-O");
        post(a.adminToken(), "/api/org/members", again, 409);
        assertThat(other.membershipId()).isPositive();
        assertThat(auditText(a.adminToken())).contains("re-added");
    }

    @Test
    void bulkRemoveWithGuardsAndAudit() throws Exception {
        College a = newCollege("RmBulk"), b = newCollege("RmBulkOther");
        Dept maths = newDept(a.adminToken(), "Maths");
        Person s1 = newMember(a.adminToken(), "STUDENT", List.of(maths.id()), "BR-" + run + "-1");
        Person s2 = newMember(a.adminToken(), "STUDENT", List.of(maths.id()), "BR-" + run + "-2");
        Person foreign = newMember(b.adminToken(), "TEACHER", List.of(newDept(b.adminToken(), "X").id()), null);
        post(a.adminToken(), "/api/org/members/" + s2.membershipId() + "/suspend", null, 200);
        long admin1 = get(a.adminToken(), "/api/org/members?role=COLLEGE_ADMIN&q=" + a.adminUser(), 200).at("/items/0/membershipId").asLong();

        JsonNode res = post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "REMOVE",
                "membershipIds", List.of(s1.membershipId(), s2.membershipId(), admin1, foreign.membershipId()), "reason", "graduated"), 200);
        assertThat(res.get("okCount").asInt()).isEqualTo(2);
        assertThat(res.at("/results/2/errorCode").asText()).isEqualTo("LAST_ADMIN");
        assertThat(res.at("/results/3/errorCode").asText()).isEqualTo("NOT_FOUND");
        assertThat(get(b.adminToken(), "/api/org/members?role=TEACHER", 200).at("/items/0/status").asText()).isEqualTo("ACTIVE");
        // already removed -> invalid transition
        assertThat(post(a.adminToken(), "/api/org/members/bulk", Map.of("action", "REMOVE", "membershipIds", List.of(s1.membershipId())), 200)
                .at("/results/0/errorCode").asText()).isEqualTo("INVALID_TRANSITION");
        String audit = auditText(a.adminToken());
        assertThat(audit.split("MEMBER_REMOVED", -1).length - 1).isEqualTo(2);
        assertThat(audit).contains("bulk, reason=graduated");
        assertThat(get(a.adminToken(), "/api/org/members?status=REMOVED", 200).get("items")).hasSize(2);
    }
}
