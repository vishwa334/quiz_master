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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 3 end to end on the real PostgreSQL schema "it_test": real JWTs from POST /api/login, real tenant isolation.
 * Every name, email and username carries a per-run suffix, so reruns on the same schema never collide.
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
class OrganisationIntegrationTest {

    static final String PW = "Passw0rd!2026";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    final AtomicInteger seq = new AtomicInteger();
    String platformAdmin;     // username
    String adminToken;        // platform admin JWT

    record College(long id, String name, String adminUser, String adminEmail, String adminToken) {}
    record Person(long membershipId, String username, String email, String token) {}
    record Dept(long id, String code) {}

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
        String text = res.getContentAsString();
        assertThat(res.getStatus()).as("%s %s -> %s", method, url, text).isEqualTo(expected);
        return text.isBlank() ? json.createObjectNode() : json.readTree(text);
    }

    JsonNode get(String tok, String url, int status) throws Exception { return send(HttpMethod.GET, tok, url, null, status); }
    JsonNode post(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.POST, tok, url, body, status); }
    JsonNode put(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.PUT, tok, url, body, status); }

    JsonNode login(String identifier, String password) throws Exception {
        return post(null, "/api/login", Map.of("username", identifier, "password", password), 200);
    }

    String token(String identifier) throws Exception {
        return login(identifier, PW).get("jwtToken").asText();
    }

    String errorCode(JsonNode body) {
        return body.path("error").path("code").asText();
    }

    /** Admin creates a college; the first college admin has only a temporary password. */
    JsonNode createCollegeRaw(String name, String adminUser, String adminEmail) throws Exception {
        return post(adminToken, "/api/admin/organisations", Map.of("name", name, "contactEmail", "c@example.test",
                "contactPhone", "0123456789", "address", "Main road",
                "collegeAdmin", Map.of("firstName", "Cora", "lastName", "Admin", "email", adminEmail, "username", adminUser)), 200);
    }

    /** College created, admin has changed the temporary password and holds an organisation token. */
    College newCollege(String label) throws Exception {
        String name = label + " College " + uniq("n");
        String user = uniq("cadm");
        String email = user + "@example.test";
        JsonNode created = createCollegeRaw(name, user, email);
        String temp = created.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return new College(created.at("/organisation/id").asLong(), name, user, email, token(user));
    }

    Dept newDept(String tok, String name) throws Exception {
        JsonNode d = post(tok, "/api/org/departments", Map.of("name", name + " " + uniq("d")), 200);
        return new Dept(d.get("id").asLong(), d.get("joinCode").asText());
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

    JsonNode register(String user, String email, Map<String, Object> extra, int status) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("firstName", "Reg", "lastName", "User",
                "username", user, "password", PW, "email", email));
        body.putAll(extra);
        return post(null, "/api/register", body, status);
    }

    List<String> ids(JsonNode page, String field) {
        List<String> out = new ArrayList<>();
        page.get("items").forEach(i -> out.add(i.get(field).asText()));
        return out;
    }

    String switched(String token, Long orgId) throws Exception {
        HashMap<String, Object> body = new HashMap<>();
        body.put("organisationId", orgId);
        return post(token, "/api/auth/switch-organisation", body, 200).get("jwtToken").asText();
    }

    long applyCollege(String label) throws Exception {
        String u = uniq("ap");
        return post(null, "/api/public/college-applications", Map.of("collegeName", label + " " + uniq("n"), "contactEmail", "c@example.test",
                "applicant", Map.of("firstName", "A", "email", u + "@example.test", "username", u, "password", PW)), 200).get("organisationId").asLong();
    }

    // ------------------------------------------------------------------ 1

    @Test
    void adminCreatesCollegesAndTemporaryPasswordForcesChange() throws Exception {
        String userA = uniq("cadm"), userB = uniq("cadm");
        JsonNode a = createCollegeRaw("Alpha " + uniq("n"), userA, userA + "@example.test");
        JsonNode b = createCollegeRaw("Beta " + uniq("n"), userB, userB + "@example.test");
        assertThat(a.at("/organisation/status").asText()).isEqualTo("ACTIVE");
        assertThat(a.at("/organisation/slug").asText()).isNotBlank();
        String temp = a.get("temporaryPassword").asText();
        assertThat(temp).matches("[A-Za-z0-9]{16}");
        assertThat(b.get("temporaryPassword").asText()).isNotEqualTo(temp);

        JsonNode loginRes = login(userA, temp);
        assertThat(loginRes.get("mustChangePassword").asBoolean()).isTrue();
        assertThat(loginRes.get("activeOrganisationId").asLong()).isEqualTo(a.at("/organisation/id").asLong());
        assertThat(loginRes.at("/user/username").asText()).isEqualTo(userA);
        assertThat(loginRes.toString()).doesNotContain("\"password\"");
        String t = loginRes.get("jwtToken").asText();

        // everything except login, /api/me and /api/me/password is blocked
        JsonNode blocked = get(t, "/api/org/profile", 403);
        assertThat(errorCode(blocked)).isEqualTo("PASSWORD_CHANGE_REQUIRED");
        assertThat(errorCode(get(t, "/api/quiz/", 403))).isEqualTo("PASSWORD_CHANGE_REQUIRED");
        assertThat(errorCode(post(t, "/api/org/departments", Map.of("name", "x"), 403))).isEqualTo("PASSWORD_CHANGE_REQUIRED");
        assertThat(get(t, "/api/me", 200).get("mustChangePassword").asBoolean()).isTrue();

        // wrong current password, too short new password, then the right one
        post(t, "/api/me/password", Map.of("currentPassword", "wrong-wrong", "newPassword", PW), 400);
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", "short"), 400);
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        get(t, "/api/org/profile", 401); // the token from before the change ends with the change (SEC-02); the new password gives a fresh one
        t = login(userA, PW).get("jwtToken").asText();
        get(t, "/api/org/profile", 200);
        assertThat(get(t, "/api/me", 200).get("mustChangePassword").asBoolean()).isFalse();
        post(null, "/api/login", Map.of("username", userA, "password", temp), 401);
        assertThat(login(userA, PW).get("mustChangePassword").asBoolean()).isFalse();

        // an existing person (found by email) gets the membership but no new password
        JsonNode third = createCollegeRaw("Gamma " + uniq("n"), uniq("ignored"), userA + "@example.test");
        assertThat(third.has("temporaryPassword")).isFalse();
        assertThat(third.at("/collegeAdmin/username").asText()).isEqualTo(userA);

        // taken username for a new person: 409
        assertThat(errorCode(post(adminToken, "/api/admin/organisations", Map.of("name", "Dup " + uniq("n"),
                "collegeAdmin", Map.of("firstName", "X", "email", uniq("x") + "@example.test", "username", userA)), 409))).isEqualTo("CONFLICT");

        // detail with counts
        JsonNode detail = get(adminToken, "/api/admin/organisations/" + a.at("/organisation/id").asLong(), 200);
        assertThat(detail.get("departments").asLong()).isZero();
        assertThat(detail.get("teachers").asLong()).isZero();
        assertThat(detail.get("students").asLong()).isZero();
        get(adminToken, "/api/admin/organisations/99999999", 404);
    }

    // ------------------------------------------------------------------ 2

    @Test
    void applicationApproveAndRejectPaths() throws Exception {
        String user = uniq("appl"), email = user + "@example.test";
        String name = "Applied College " + uniq("n");
        Map<String, Object> body = Map.of("collegeName", name, "contactEmail", "c@example.test", "contactPhone", "123",
                "address", "Road 1", "applicant", Map.of("firstName", "Ann", "lastName", "Plicant", "email", email,
                        "username", user, "password", PW));
        JsonNode res = post(null, "/api/public/college-applications", body, 200);
        long orgId = res.get("organisationId").asLong();
        assertThat(res.get("status").asText()).isEqualTo("APPLIED");

        // taken email (any case) and taken username: 409
        post(null, "/api/public/college-applications", Map.of("collegeName", "Other " + uniq("n"), "contactEmail", "c@example.test",
                "applicant", Map.of("firstName", "A", "email", email.toUpperCase(), "username", uniq("zz"), "password", PW)), 409);
        post(null, "/api/public/college-applications", Map.of("collegeName", "Other " + uniq("n"), "contactEmail", "c@example.test",
                "applicant", Map.of("firstName", "A", "email", uniq("zz") + "@example.test", "username", user, "password", PW)), 409);

        // applicant can log in but holds no college authority yet
        JsonNode l = login(user, PW);
        assertThat(l.get("activeOrganisationId").isNull()).isTrue();
        assertThat(l.at("/memberships/0/status").asText()).isEqualTo("PENDING");
        assertThat(l.at("/memberships/0/role").asText()).isEqualTo("COLLEGE_ADMIN");
        String early = l.get("jwtToken").asText();
        get(early, "/api/org/profile", 403);

        // only the platform admin decides
        post(early, "/api/admin/organisations/" + orgId + "/approve", null, 403);
        post(null, "/api/admin/organisations/" + orgId + "/approve", null, 401);

        JsonNode listed = get(adminToken, "/api/admin/organisations?status=APPLIED&q=" + name.substring("Applied College ".length()), 200);
        assertThat(ids(listed, "id")).contains(String.valueOf(orgId));

        assertThat(post(adminToken, "/api/admin/organisations/" + orgId + "/approve", null, 200).get("status").asText()).isEqualTo("ACTIVE");
        assertThat(errorCode(post(adminToken, "/api/admin/organisations/" + orgId + "/approve", null, 409))).isEqualTo("CONFLICT");
        post(adminToken, "/api/admin/organisations/" + orgId + "/reactivate", null, 409);
        post(adminToken, "/api/admin/organisations/" + orgId + "/reject", Map.of("reason", "late"), 409);

        JsonNode l2 = login(user, PW);
        assertThat(l2.get("activeOrganisationId").asLong()).isEqualTo(orgId);
        assertThat(get(l2.get("jwtToken").asText(), "/api/org/profile", 200).get("name").asText()).isEqualTo(name);

        // reject path
        String user2 = uniq("appl");
        long org2 = post(null, "/api/public/college-applications", Map.of("collegeName", "Rejected " + uniq("n"), "contactEmail", "c@example.test",
                "applicant", Map.of("firstName", "B", "email", user2 + "@example.test", "username", user2, "password", PW)), 200).get("organisationId").asLong();
        JsonNode rejected = post(adminToken, "/api/admin/organisations/" + org2 + "/reject", Map.of("reason", "Not a college"), 200);
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
        assertThat(rejected.get("statusReason").asText()).isEqualTo("Not a college");
        JsonNode l3 = login(user2, PW);
        assertThat(l3.get("activeOrganisationId").isNull()).isTrue();
        assertThat(l3.at("/memberships/0/status").asText()).isEqualTo("REJECTED");
        get(l3.get("jwtToken").asText(), "/api/org/profile", 403);
        post(adminToken, "/api/admin/organisations/" + org2 + "/approve", null, 409);
    }

    // ------------------------------------------------------------------ 3

    @Test
    void joinCodeFlowAndRegistrationNumbers() throws Exception {
        College a = newCollege("JoinA"), b = newCollege("JoinB");
        Dept a1 = newDept(a.adminToken(), "Maths"), b1 = newDept(b.adminToken(), "Maths");

        String stu = uniq("stu"), email = stu + "@example.test";
        JsonNode registered = register(stu, email, Map.of("joinCode", a1.code().toLowerCase(), "joinAs", "STUDENT", "registrationNo", "R-100"), 200);
        assertThat(registered.get("email").asText()).isEqualTo(email);
        assertThat(registered.toString()).doesNotContain("password");

        JsonNode l = login(stu, PW);
        assertThat(l.get("activeOrganisationId").isNull()).isTrue();
        assertThat(l.at("/memberships/0/status").asText()).isEqualTo("PENDING");
        assertThat(l.at("/memberships/0/departments/0/id").asLong()).isEqualTo(a1.id());
        String pendingToken = l.get("jwtToken").asText();
        get(pendingToken, "/api/org/departments", 403);

        // bad input: unknown code, missing registration number, missing joinAs
        JsonNode bad = register(uniq("bad"), uniq("bad") + "@example.test", Map.of("joinCode", "ZZZZZZZZ", "joinAs", "STUDENT", "registrationNo", "R-1"), 400);
        assertThat(bad.at("/error/fields/joinCode").asText()).isNotBlank();
        assertThat(register(uniq("bad"), uniq("bad") + "@example.test", Map.of("joinCode", a1.code(), "joinAs", "STUDENT"), 400)
                .at("/error/fields/registrationNo").asText()).isNotBlank();
        assertThat(register(uniq("bad"), uniq("bad") + "@example.test", Map.of("joinCode", a1.code()), 400)
                .at("/error/fields/joinAs").asText()).isNotBlank();

        // same registration number in the same college (any case): 409, and no account is left behind
        String dup = uniq("dup");
        assertThat(errorCode(register(dup, dup + "@example.test", Map.of("joinCode", a1.code(), "joinAs", "STUDENT", "registrationNo", "r-100"), 409))).isEqualTo("CONFLICT");
        post(null, "/api/login", Map.of("username", dup, "password", PW), 401);
        // same number in another college is fine
        String other = uniq("oth");
        register(other, other + "@example.test", Map.of("joinCode", b1.code(), "joinAs", "STUDENT", "registrationNo", "R-100"), 200);

        // college admin approves; the student gets ORG_STUDENT
        JsonNode pending = get(a.adminToken(), "/api/org/members?status=PENDING", 200);
        assertThat(pending.get("items")).hasSize(1);
        assertThat(pending.at("/items/0/username").asText()).isEqualTo(stu);
        long membershipId = pending.at("/items/0/membershipId").asLong();
        assertThat(post(a.adminToken(), "/api/org/members/" + membershipId + "/approve", null, 200).get("status").asText()).isEqualTo("ACTIVE");
        post(a.adminToken(), "/api/org/members/" + membershipId + "/approve", null, 409);

        JsonNode l2 = login(stu, PW);
        assertThat(l2.get("activeOrganisationId").asLong()).isEqualTo(a.id());
        String studentToken = l2.get("jwtToken").asText();
        JsonNode depts = get(studentToken, "/api/org/departments", 200);
        assertThat(depts.get("items")).hasSize(1);
        assertThat(depts.at("/items/0/id").asLong()).isEqualTo(a1.id());
        assertThat(depts.toString()).doesNotContain("joinCode");
        assertThat(get(a.adminToken(), "/api/org/departments", 200).toString()).contains("joinCode");
        get(studentToken, "/api/org/profile", 200);

        // an existing user asks to join with POST /api/me/memberships
        String x = uniq("exist");
        register(x, x + "@example.test", Map.of(), 200);
        String xt = token(x);
        JsonNode req = post(xt, "/api/me/memberships", Map.of("joinCode", b1.code(), "joinAs", "TEACHER"), 200);
        assertThat(req.get("status").asText()).isEqualTo("PENDING");
        assertThat(req.get("role").asText()).isEqualTo("TEACHER");
        assertThat(req.get("organisationId").asLong()).isEqualTo(b.id());
        post(xt, "/api/me/memberships", Map.of("joinCode", b1.code(), "joinAs", "TEACHER"), 409);
        post(null, "/api/me/memberships", Map.of("joinCode", b1.code(), "joinAs", "TEACHER"), 401);

        // an archived department's code stops working
        post(a.adminToken(), "/api/org/departments/" + a1.id() + "/archive", null, 200);
        register(uniq("late"), uniq("late") + "@example.test", Map.of("joinCode", a1.code(), "joinAs", "TEACHER"), 400);
    }

    // ------------------------------------------------------------------ 4

    @Test
    void isolationMatrix() throws Exception {
        College a = newCollege("IsoA"), b = newCollege("IsoB");
        Dept a1 = newDept(a.adminToken(), "A1"), b1 = newDept(b.adminToken(), "B1");
        Person teacherA = newMember(a.adminToken(), "TEACHER", List.of(a1.id()), null);
        Person studentA = newMember(a.adminToken(), "STUDENT", List.of(a1.id()), "ISO-A-1");
        Person studentB = newMember(b.adminToken(), "STUDENT", List.of(b1.id()), "ISO-B-1");
        long memA = teacherA.membershipId();
        long memB = studentB.membershipId();

        // college admin A against B's ids: always 404
        String t = a.adminToken();
        for (String path : List.of("/api/org/members/" + memB + "/approve", "/api/org/members/" + memB + "/reject",
                "/api/org/members/" + memB + "/suspend", "/api/org/members/" + memB + "/reactivate",
                "/api/org/departments/" + b1.id() + "/archive", "/api/org/departments/" + b1.id() + "/regenerate-code")) {
            assertThat(errorCode(post(t, path, null, 404))).as(path).isEqualTo("NOT_FOUND");
        }
        put(t, "/api/org/departments/" + b1.id(), Map.of("name", "Hijack"), 404);
        put(t, "/api/org/members/" + memB + "/departments", Map.of("departmentIds", List.of(a1.id())), 404);
        put(t, "/api/org/members/" + memA + "/departments", Map.of("departmentIds", List.of(b1.id())), 404);
        post(t, "/api/org/members", Map.of("firstName", "N", "email", uniq("n") + "@example.test", "username", uniq("n"),
                "role", "TEACHER", "departmentIds", List.of(b1.id())), 404);
        get(t, "/api/org/members?departmentId=" + b1.id(), 404);

        // nothing of B changed
        JsonNode bDepts = get(b.adminToken(), "/api/org/departments", 200);
        assertThat(bDepts.at("/items/0/status").asText()).isEqualTo("ACTIVE");
        assertThat(bDepts.at("/items/0/joinCode").asText()).isEqualTo(b1.code());
        assertThat(get(b.adminToken(), "/api/org/members?role=STUDENT", 200).at("/items/0/status").asText()).isEqualTo("ACTIVE");

        // A's lists never contain B's rows
        assertThat(ids(get(t, "/api/org/members?limit=100", 200), "membershipId")).doesNotContain(String.valueOf(memB));
        assertThat(ids(get(t, "/api/org/departments?limit=100", 200), "id")).doesNotContain(String.valueOf(b1.id()));

        // teacher and student: endpoints they may call give 404 for B's id, the others are 403 (role check first)
        get(teacherA.token(), "/api/org/members?departmentId=" + b1.id(), 404);
        for (Person p : List.of(teacherA, studentA)) {
            post(p.token(), "/api/org/members/" + memB + "/approve", null, 403);
            post(p.token(), "/api/org/members/" + memB + "/suspend", null, 403);
            post(p.token(), "/api/org/departments/" + b1.id() + "/archive", null, 403);
            post(p.token(), "/api/org/departments/" + b1.id() + "/regenerate-code", null, 403);
            put(p.token(), "/api/org/departments/" + b1.id(), Map.of("name", "x"), 403);
            put(p.token(), "/api/org/members/" + memB + "/departments", Map.of("departmentIds", List.of(a1.id())), 403);
        }
        get(studentA.token(), "/api/org/members?departmentId=" + b1.id(), 403);

        // a token without an active organisation is 403 on every /api/org endpoint
        String nobody = uniq("nobody");
        register(nobody, nobody + "@example.test", Map.of(), 200);
        for (String tok : List.of(token(nobody), switched(a.adminToken(), null))) {
            get(tok, "/api/org/profile", 403);
            put(tok, "/api/org/profile", Map.of("name", "x"), 403);
            get(tok, "/api/org/departments", 403);
            post(tok, "/api/org/departments", Map.of("name", "x"), 403);
            put(tok, "/api/org/departments/" + a1.id(), Map.of("name", "x"), 403);
            post(tok, "/api/org/departments/" + a1.id() + "/archive", null, 403);
            post(tok, "/api/org/departments/" + a1.id() + "/regenerate-code", null, 403);
            get(tok, "/api/org/members", 403);
            post(tok, "/api/org/members", Map.of("firstName", "x", "email", "x@example.test", "role", "TEACHER"), 403);
            post(tok, "/api/org/members/" + memA + "/approve", null, 403);
            post(tok, "/api/org/members/" + memA + "/reject", null, 403);
            post(tok, "/api/org/members/" + memA + "/suspend", null, 403);
            post(tok, "/api/org/members/" + memA + "/reactivate", null, 403);
            put(tok, "/api/org/members/" + memA + "/departments", Map.of("departmentIds", List.of(a1.id())), 403);
            get(tok, "/api/org/audit-log", 403);
        }
        get(null, "/api/org/profile", 401);
    }

    // ------------------------------------------------------------------ 5, 6

    @Test
    void teacherSeesOnlyStudentsOfOwnDepartments() throws Exception {
        College a = newCollege("Scope");
        Dept a1 = newDept(a.adminToken(), "A1"), a2 = newDept(a.adminToken(), "A2");
        Person teacher = newMember(a.adminToken(), "TEACHER", List.of(a1.id()), null);
        Person s1 = newMember(a.adminToken(), "STUDENT", List.of(a1.id()), "SC-1");
        Person s2 = newMember(a.adminToken(), "STUDENT", List.of(a2.id()), "SC-2");

        JsonNode seen = get(teacher.token(), "/api/org/members", 200);
        assertThat(ids(seen, "username")).containsExactly(s1.username());
        assertThat(get(teacher.token(), "/api/org/members?departmentId=" + a2.id(), 200).get("items")).isEmpty();
        assertThat(get(teacher.token(), "/api/org/members?role=TEACHER", 200).get("items")).isEmpty();
        assertThat(ids(get(teacher.token(), "/api/org/members?q=" + s1.username(), 200), "username")).containsExactly(s1.username());

        // college admin sees everybody
        assertThat(ids(get(a.adminToken(), "/api/org/members?limit=100", 200), "username"))
                .contains(s1.username(), s2.username(), teacher.username(), a.adminUser());
        assertThat(ids(get(a.adminToken(), "/api/org/members?departmentId=" + a2.id(), 200), "username")).containsExactly(s2.username());

        // moving the teacher to A2 moves what they see
        put(a.adminToken(), "/api/org/members/" + teacher.membershipId() + "/departments", Map.of("departmentIds", List.of(a2.id())), 200);
        assertThat(ids(get(teacher.token(), "/api/org/members", 200), "username")).containsExactly(s2.username());
    }

    @Test
    void rolesAndJoinCodeVisibility() throws Exception {
        College a = newCollege("Roles");
        Dept a1 = newDept(a.adminToken(), "A1"), a2 = newDept(a.adminToken(), "A2");
        Person teacher = newMember(a.adminToken(), "TEACHER", List.of(a1.id()), null);
        Person student = newMember(a.adminToken(), "STUDENT", List.of(a1.id()), "RV-1");

        // students: no college-admin or teacher endpoints
        post(student.token(), "/api/org/departments", Map.of("name", "x"), 403);
        get(student.token(), "/api/org/members", 403);
        get(student.token(), "/api/org/audit-log", 403);
        put(student.token(), "/api/org/profile", Map.of("name", "x"), 403);
        get(student.token(), "/api/org/profile", 200);
        // teachers: read-only for departments, no admin actions
        post(teacher.token(), "/api/org/departments", Map.of("name", "x"), 403);
        put(teacher.token(), "/api/org/profile", Map.of("name", "x"), 403);
        post(teacher.token(), "/api/org/members/" + student.membershipId() + "/suspend", null, 403);
        post(teacher.token(), "/api/org/members", Map.of("firstName", "x", "email", "x@example.test", "role", "STUDENT"), 403);
        get(teacher.token(), "/api/org/audit-log", 403);

        // join codes: only the college admin sees them; teacher and student see only their own department
        JsonNode forTeacher = get(teacher.token(), "/api/org/departments", 200);
        assertThat(ids(forTeacher, "id")).containsExactly(String.valueOf(a1.id()));
        assertThat(forTeacher.toString()).doesNotContain("joinCode").doesNotContain(a1.code());
        assertThat(get(student.token(), "/api/org/departments", 200).toString()).doesNotContain("joinCode");
        JsonNode forAdmin = get(a.adminToken(), "/api/org/departments", 200);
        assertThat(ids(forAdmin, "id")).contains(String.valueOf(a1.id()), String.valueOf(a2.id()));
        assertThat(forAdmin.toString()).contains(a1.code()).contains(a2.code());

        // the platform admin has no college authority
        get(adminToken, "/api/org/profile", 403);
        // department-count rules and archived departments
        post(a.adminToken(), "/api/org/members", Map.of("firstName", "x", "email", uniq("x") + "@example.test", "username", uniq("x"),
                "role", "STUDENT", "departmentIds", List.of(a1.id(), a2.id()), "registrationNo", "RV-2"), 400);
        post(a.adminToken(), "/api/org/members", Map.of("firstName", "x", "email", uniq("x") + "@example.test", "username", uniq("x"),
                "role", "TEACHER", "departmentIds", List.of()), 400);
        post(a.adminToken(), "/api/org/members", Map.of("firstName", "x", "email", uniq("x") + "@example.test", "username", uniq("x"),
                "role", "COLLEGE_ADMIN", "departmentIds", List.of(a1.id())), 400);
        put(a.adminToken(), "/api/org/members/" + student.membershipId() + "/departments", Map.of("departmentIds", List.of(a1.id(), a2.id())), 400);
        JsonNode moved = put(a.adminToken(), "/api/org/members/" + student.membershipId() + "/departments", Map.of("departmentIds", List.of(a2.id())), 200);
        assertThat(moved.at("/departments/0/id").asLong()).isEqualTo(a2.id());
        post(a.adminToken(), "/api/org/departments/" + a2.id() + "/archive", null, 200);
        post(a.adminToken(), "/api/org/departments/" + a2.id() + "/archive", null, 409);
        put(a.adminToken(), "/api/org/members/" + student.membershipId() + "/departments", Map.of("departmentIds", List.of(a2.id())), 409);

        // regenerating a code replaces it
        JsonNode regen = post(a.adminToken(), "/api/org/departments/" + a1.id() + "/regenerate-code", null, 200);
        assertThat(regen.get("joinCode").asText()).isNotEqualTo(a1.code()).hasSize(8);
        register(uniq("old"), uniq("old") + "@example.test", Map.of("joinCode", a1.code(), "joinAs", "TEACHER"), 400);
        register(uniq("new"), uniq("new") + "@example.test", Map.of("joinCode", regen.get("joinCode").asText(), "joinAs", "TEACHER"), 200);
        // duplicate department name (any case): 409
        String a1Name = forAdmin.at("/items/1/name").asText();
        post(a.adminToken(), "/api/org/departments", Map.of("name", a1Name.toUpperCase()), 409);
    }

    // ------------------------------------------------------------------ 7

    @Test
    void switchingOrganisation() throws Exception {
        String user = uniq("multi"), email = user + "@example.test";
        String nameA = "SwitchA " + uniq("n"), nameB = "SwitchB " + uniq("n");
        JsonNode a = createCollegeRaw(nameA, user, email);
        String temp = a.get("temporaryPassword").asText();
        String t0 = login(user, temp).get("jwtToken").asText();
        post(t0, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        long idA = a.at("/organisation/id").asLong();
        // same person becomes admin of a second college (found by email, no new password)
        JsonNode b = createCollegeRaw(nameB, uniq("ignored"), email);
        long idB = b.at("/organisation/id").asLong();
        assertThat(b.has("temporaryPassword")).isFalse();
        College c = newCollege("SwitchC");

        JsonNode l = login(user, PW);
        assertThat(l.get("memberships")).hasSize(2);
        assertThat(l.get("activeOrganisationId").isNull()).isTrue();      // two colleges: no automatic choice
        String none = l.get("jwtToken").asText();
        get(none, "/api/org/profile", 403);

        String ta = switched(none, idA);
        String tb = switched(none, idB);
        assertThat(get(ta, "/api/org/profile", 200).get("name").asText()).isEqualTo(nameA);
        assertThat(get(tb, "/api/org/profile", 200).get("name").asText()).isEqualTo(nameB);
        assertThat(get(ta, "/api/me", 200).get("activeOrganisationId").asLong()).isEqualTo(idA);

        Dept inA = newDept(ta, "OnlyInA");
        assertThat(ids(get(ta, "/api/org/departments", 200), "id")).contains(String.valueOf(inA.id()));
        assertThat(get(tb, "/api/org/departments", 200).get("items")).isEmpty();
        put(tb, "/api/org/departments/" + inA.id(), Map.of("name", "x"), 404);  // A's department from B's session

        // not a member of C: 403; switching to nothing works
        post(none, "/api/auth/switch-organisation", Map.of("organisationId", c.id()), 403);
        post(none, "/api/auth/switch-organisation", Map.of("organisationId", 99999999L), 403);
        get(switched(ta, null), "/api/org/profile", 403);
        post(null, "/api/auth/switch-organisation", Map.of("organisationId", idA), 401);
    }

    // ------------------------------------------------------------------ 8

    @Test
    void suspendingAnOrganisationRemovesOrgAuthorityAndReactivateRestoresIt() throws Exception {
        College a = newCollege("Susp");
        Dept d = newDept(a.adminToken(), "D");
        Person teacher = newMember(a.adminToken(), "TEACHER", List.of(d.id()), null);
        get(a.adminToken(), "/api/org/profile", 200);
        get(teacher.token(), "/api/org/departments", 200);

        JsonNode suspended = post(adminToken, "/api/admin/organisations/" + a.id() + "/suspend", Map.of("reason", "Unpaid"), 200);
        assertThat(suspended.get("status").asText()).isEqualTo("SUSPENDED");
        get(a.adminToken(), "/api/org/profile", 403);
        get(teacher.token(), "/api/org/departments", 403);
        // login still works, with no active college
        JsonNode l = login(a.adminUser(), PW);
        assertThat(l.get("activeOrganisationId").isNull()).isTrue();
        assertThat(get(a.adminToken(), "/api/me", 200).at("/memberships/0/organisationStatus").asText()).isEqualTo("SUSPENDED");
        post(adminToken, "/api/admin/organisations/" + a.id() + "/suspend", null, 409);
        post(a.adminToken(), "/api/auth/switch-organisation", Map.of("organisationId", a.id()), 403);

        post(adminToken, "/api/admin/organisations/" + a.id() + "/reactivate", null, 200);
        get(a.adminToken(), "/api/org/profile", 200);          // the same token works again
        get(teacher.token(), "/api/org/departments", 200);
    }

    // ------------------------------------------------------------------ 9

    @Test
    void lastCollegeAdminAndSelfCannotBeSuspended() throws Exception {
        College a = newCollege("Last");
        long adminMembership = get(a.adminToken(), "/api/org/members?role=COLLEGE_ADMIN", 200).at("/items/0/membershipId").asLong();
        // the only admin: cannot suspend or reject self
        assertThat(errorCode(post(a.adminToken(), "/api/org/members/" + adminMembership + "/suspend", null, 409))).isEqualTo("CONFLICT");
        post(a.adminToken(), "/api/org/members/" + adminMembership + "/reject", null, 409);

        // second admin: either can be suspended by the other, never self, never the last one
        Person second = newMember(a.adminToken(), "COLLEGE_ADMIN", List.of(), null);
        post(a.adminToken(), "/api/org/members/" + adminMembership + "/suspend", null, 409);          // self
        post(second.token(), "/api/org/members/" + second.membershipId() + "/suspend", null, 409);   // self
        assertThat(post(a.adminToken(), "/api/org/members/" + second.membershipId() + "/suspend", null, 200).get("status").asText()).isEqualTo("SUSPENDED");
        get(second.token(), "/api/org/profile", 403);                       // suspended admin lost the authority
        post(a.adminToken(), "/api/org/members/" + adminMembership + "/suspend", null, 409);          // now the last one
        post(a.adminToken(), "/api/org/members/" + second.membershipId() + "/suspend", null, 409);   // already suspended
        post(a.adminToken(), "/api/org/members/" + second.membershipId() + "/reactivate", null, 200);
        get(second.token(), "/api/org/profile", 200);

        // platform admin: cannot suspend self; suspended accounts cannot log in and lose their tokens
        long adminId = get(adminToken, "/api/me", 200).at("/user/userId").asLong();
        assertThat(errorCode(post(adminToken, "/api/admin/users/" + adminId + "/suspend", null, 409))).isEqualTo("CONFLICT");
        long secondUser = get(second.token(), "/api/me", 200).at("/user/userId").asLong();
        post(adminToken, "/api/admin/users/" + secondUser + "/suspend", null, 200);
        post(null, "/api/login", Map.of("username", second.username(), "password", PW), 401);
        get(second.token(), "/api/me", 401);
        post(adminToken, "/api/admin/users/" + secondUser + "/suspend", null, 409);
        post(adminToken, "/api/admin/users/" + secondUser + "/reactivate", null, 200);
        login(second.username(), PW);
        post(adminToken, "/api/admin/users/" + secondUser + "/reactivate", null, 409);
        post(a.adminToken(), "/api/admin/users/" + secondUser + "/suspend", null, 403);
        assertThat(ids(get(adminToken, "/api/admin/users?q=" + second.username(), 200), "userId")).containsExactly(String.valueOf(secondUser));
        get(adminToken, "/api/admin/users?status=BOGUS", 400);
    }

    // ------------------------------------------------------------------ 10

    @Test
    void loginByEmailAndUniqueEmailInAnyCase() throws Exception {
        String user = uniq("mail");
        String email = "Mixed." + user + "@Example.test";
        register(user, email, Map.of(), 200);
        assertThat(login(email.toLowerCase(), PW).at("/user/username").asText()).isEqualTo(user);
        assertThat(login(email, PW).at("/user/username").asText()).isEqualTo(user);
        assertThat(login(user, PW).at("/user/email").asText()).isEqualTo(email);
        post(null, "/api/login", Map.of("username", email, "password", "wrong-password"), 401);

        JsonNode dup = register(uniq("dupmail"), email.toUpperCase(), Map.of(), 409);
        assertThat(errorCode(dup)).isEqualTo("CONFLICT");
        register(uniq("dupmail"), email.toLowerCase(), Map.of(), 409);
        register(user, uniq("fresh") + "@example.test", Map.of(), 409);   // username still unique

        // email is required for new accounts
        JsonNode noEmail = post(null, "/api/register", Map.of("firstName", "N", "username", uniq("noemail"), "password", PW), 400);
        assertThat(noEmail.at("/error/fields/email").asText()).isNotBlank();
        post(null, "/api/register", Map.of("firstName", "N", "username", uniq("noemail"), "password", PW, "email", "not-an-email"), 400);

        // platform admin can find the account by text
        assertThat(ids(get(adminToken, "/api/admin/users?q=" + user.toUpperCase(), 200), "username")).containsExactly(user);
    }

    // ------------------------------------------------------------------ cursor paging

    @Test
    void listsUseCursorPaging() throws Exception {
        College a = newCollege("Paging");
        List<Long> created = new ArrayList<>();
        for (int i = 0; i < 5; i++) created.add(newDept(a.adminToken(), "P").id());
        JsonNode p1 = get(a.adminToken(), "/api/org/departments?limit=2", 200);
        assertThat(p1.get("items")).hasSize(2);
        assertThat(p1.get("nextCursor").isNull()).isFalse();
        assertThat(p1.at("/items/0/id").asLong()).isEqualTo(created.get(4));      // newest first
        JsonNode p2 = get(a.adminToken(), "/api/org/departments?limit=2&cursor=" + p1.get("nextCursor").asLong(), 200);
        assertThat(ids(p2, "id")).containsExactly(String.valueOf(created.get(2)), String.valueOf(created.get(1)));
        JsonNode p3 = get(a.adminToken(), "/api/org/departments?limit=2&cursor=" + p2.get("nextCursor").asLong(), 200);
        assertThat(ids(p3, "id")).containsExactly(String.valueOf(created.get(0)));
        assertThat(p3.get("nextCursor").isNull()).isTrue();
        get(a.adminToken(), "/api/org/departments?limit=0", 400);
        get(a.adminToken(), "/api/org/departments?limit=101", 400);
        JsonNode orgs = get(adminToken, "/api/admin/organisations?limit=1", 200);
        assertThat(orgs.get("items")).hasSize(1);
        assertThat(orgs.get("nextCursor").isNull()).isFalse();
    }

    // ------------------------------------------------------------------ 11

    @Test
    void auditRowsAreWrittenForEveryActionAndTheCollegeViewIsScoped() throws Exception {
        College a = newCollege("Audit");
        Dept d = newDept(a.adminToken(), "D");
        put(a.adminToken(), "/api/org/departments/" + d.id(), Map.of("name", "Renamed " + uniq("d")), 200);
        post(a.adminToken(), "/api/org/departments/" + d.id() + "/regenerate-code", null, 200);
        Person t = newMember(a.adminToken(), "TEACHER", List.of(d.id()), null);
        Dept d2 = newDept(a.adminToken(), "D2");
        put(a.adminToken(), "/api/org/members/" + t.membershipId() + "/departments", Map.of("departmentIds", List.of(d2.id())), 200);
        post(a.adminToken(), "/api/org/members/" + t.membershipId() + "/suspend", null, 200);
        post(a.adminToken(), "/api/org/members/" + t.membershipId() + "/reactivate", null, 200);
        post(a.adminToken(), "/api/org/departments/" + d2.id() + "/archive", null, 200);
        put(a.adminToken(), "/api/org/profile", Map.of("name", a.name() + " updated"), 200);
        // join requests: one approved, one rejected
        Dept d3 = newDept(a.adminToken(), "D3");
        String s1 = uniq("aud"), s2 = uniq("aud");
        register(s1, s1 + "@example.test", Map.of("joinCode", d3.code(), "joinAs", "STUDENT", "registrationNo", "AUD-1"), 200);
        register(s2, s2 + "@example.test", Map.of("joinCode", d3.code(), "joinAs", "STUDENT", "registrationNo", "AUD-2"), 200);
        JsonNode pending = get(a.adminToken(), "/api/org/members?status=PENDING&limit=10", 200);
        for (JsonNode m : pending.get("items")) {
            String path = m.get("username").asText().equals(s1) ? "approve" : "reject";
            post(a.adminToken(), "/api/org/members/" + m.get("membershipId").asLong() + "/" + path, null, 200);
        }
        // platform actions on the college and on a user
        post(adminToken, "/api/admin/organisations/" + a.id() + "/suspend", Map.of("reason", "audit"), 200);
        post(adminToken, "/api/admin/organisations/" + a.id() + "/reactivate", null, 200);
        long userId = get(a.adminToken(), "/api/me", 200).at("/user/userId").asLong();
        post(adminToken, "/api/admin/users/" + userId + "/suspend", null, 200);
        post(adminToken, "/api/admin/users/" + userId + "/reactivate", null, 200);

        // applications: one approved, one rejected
        long approved = applyCollege("AuditApproved");
        post(adminToken, "/api/admin/organisations/" + approved + "/approve", null, 200);
        long rejected = applyCollege("AuditRejected");
        post(adminToken, "/api/admin/organisations/" + rejected + "/reject", Map.of("reason", "no"), 200);

        Set<String> actions = new HashSet<>();
        for (long org : List.of(a.id(), approved, rejected)) {
            JsonNode log = get(adminToken, "/api/admin/audit-log?limit=100&organisationId=" + org, 200);
            log.get("items").forEach(i -> {
                actions.add(i.get("action").asText());
                assertThat(i.get("organisationId").asLong()).isEqualTo(org);
                assertThat(i.get("at").asText()).matches("\\d{4}-\\d{2}-\\d{2}T.*");
            });
        }
        for (String action : List.of("USER_SUSPENDED", "USER_REACTIVATED", "PASSWORD_CHANGED")) {
            assertThat(get(adminToken, "/api/admin/audit-log?limit=5&action=" + action, 200).get("items")).as(action).isNotEmpty();
            actions.add(action);
        }
        assertThat(actions).containsExactlyInAnyOrder("ORG_CREATED", "ORG_APPLIED", "ORG_APPROVED", "ORG_REJECTED", "ORG_SUSPENDED",
                "ORG_REACTIVATED", "ORG_UPDATED", "DEPT_CREATED", "DEPT_UPDATED", "DEPT_ARCHIVED", "DEPT_CODE_REGENERATED",
                "MEMBER_CREATED", "MEMBER_REQUESTED", "MEMBER_APPROVED", "MEMBER_REJECTED", "MEMBER_SUSPENDED", "MEMBER_REACTIVATED",
                "MEMBER_DEPARTMENTS_CHANGED", "USER_SUSPENDED", "USER_REACTIVATED", "PASSWORD_CHANGED");

        // secrets never reach the log: no join code, no password
        String all = get(adminToken, "/api/admin/audit-log?limit=100&organisationId=" + a.id(), 200).toString();
        assertThat(all).doesNotContain(d.code()).doesNotContain(d3.code()).doesNotContain(PW);

        // the college view shows only its own organisation
        College other = newCollege("AuditOther");
        JsonNode own = get(a.adminToken(), "/api/org/audit-log?limit=100", 200);
        assertThat(own.get("items")).isNotEmpty();
        own.get("items").forEach(i -> assertThat(i.get("organisationId").asLong()).isEqualTo(a.id()));
        JsonNode theirs = get(other.adminToken(), "/api/org/audit-log?limit=100", 200);
        theirs.get("items").forEach(i -> assertThat(i.get("organisationId").asLong()).isEqualTo(other.id()));
        assertThat(ids(theirs, "id")).doesNotContainAnyElementsOf(ids(own, "id"));
        // the platform audit log is for the platform admin only
        get(a.adminToken(), "/api/admin/audit-log", 403);
    }

    // ------------------------------------------------------------------ regression / contract

    @Test
    void existingEndpointsAndLoginShapeStillWork() throws Exception {
        String user = uniq("old"), email = user + "@example.test";
        register(user, email, Map.of(), 200);
        JsonNode l = login(user, PW);
        // the fields the React app has always read
        assertThat(l.at("/user/roles/0/roleName").asText()).isEqualTo("USER");
        assertThat(l.get("jwtToken").asText()).isNotBlank();
        assertThat(l.at("/user/userId").asLong()).isPositive();
        String t = l.get("jwtToken").asText();
        get(t, "/api/category/", 200);          // USER can read the catalog
        post(t, "/api/category/", Map.of("title", "no"), 403);
        get(adminToken, "/api/category/", 200);
        post(adminToken, "/api/category/", Map.of("title", "Cat " + uniq("c")), 200);
        // a platform user without a college is not an organisation member
        assertThat(get(t, "/api/me", 200).get("memberships")).isEmpty();
        get(t, "/api/admin/users", 403);
        get(null, "/api/me", 401);
    }
}
