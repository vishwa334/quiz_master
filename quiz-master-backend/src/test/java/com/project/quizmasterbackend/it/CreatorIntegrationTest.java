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

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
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
 * Phase 5 end to end on the real PostgreSQL schema "it_test": individual creators with real JWTs from POST /api/login.
 * Every name, email, username and link carries a per-run suffix, so reruns on the same schema never collide.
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
class CreatorIntegrationTest {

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

    /** A registered person with a login token; Creator adds the creator workspace made by POST /api/me/creator. */
    record Person(String username, String email, String token) {}
    record Creator(Person owner, long orgId, String slug, String token) {}

    @BeforeAll
    void createPlatformAdmin() throws Exception {
        String name = uniq("padmin");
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

    /** A link that is unique per run: a-z0-9 and hyphens only, 3-40 characters. */
    String slug(String prefix) {
        return prefix + "-" + run + seq.incrementAndGet();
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

    JsonNode me(String tok) throws Exception {
        return get(tok, "/api/me", 200);
    }

    String errorCode(JsonNode body) {
        return body.path("error").path("code").asText();
    }

    Person register(String label) throws Exception {
        String user = uniq(label);
        post(null, "/api/register", Map.of("firstName", "Pri", "lastName", "Ya", "username", user, "password", PW,
                "email", user + "@example.test"), 200);
        return new Person(user, user + "@example.test", login(user, PW).get("jwtToken").asText());
    }

    Creator newCreator(String label) throws Exception {
        Person p = register(label);
        String slug = slug(label);
        JsonNode r = post(p.token(), "/api/me/creator", Map.of("displayName", "Creator " + label, "slug", slug), 200);
        return new Creator(p, r.get("organisationId").asLong(), slug, r.get("jwtToken").asText());
    }

    MockHttpServletResponse upload(String tok, String filename, byte[] bytes) throws Exception {
        MockHttpServletRequestBuilder b = multipart("/api/creator/media").file(new MockMultipartFile("file", filename, "image/png", bytes));
        if (tok != null) b.header("Authorization", "Bearer " + tok);
        return mvc.perform(b).andReturn().getResponse();
    }

    String uploadPhoto(String tok) throws Exception {
        MockHttpServletResponse res = upload(tok, "me.png", png());
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
        return json.readTree(res.getContentAsString(StandardCharsets.UTF_8)).get("storageKey").asText();
    }

    static byte[] png() throws IOException {
        BufferedImage img = new BufferedImage(8, 5, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    int audit(String action, long orgId) {
        return count("select count(*) from audit_log where action = ? and organisation_id = ?", action, orgId);
    }

    List<String> keys(JsonNode page) {
        List<String> out = new ArrayList<>();
        page.get("items").forEach(i -> out.add(i.get("storageKey").asText()));
        return out;
    }

    Map<String, Object> profileBody(String name) {
        Map<String, Object> b = new HashMap<>();
        b.put("displayName", name);
        b.put("bio", "I teach mathematics for competitive exams.");
        b.put("qualifications", "M.Sc. Mathematics");
        b.put("subjects", List.of("Maths", "Statistics"));
        b.put("links", Map.of("website", "https://example.com/me", "youtube", "https://www.youtube.com/@me", "linkedin", "https://www.linkedin.com/in/me"));
        return b;
    }

    Map<String, Object> switchTo(Long organisationId) {
        Map<String, Object> m = new HashMap<>();
        m.put("organisationId", organisationId);
        return m;
    }

    // ---- college helpers (a teacher who also becomes a creator)

    String newCollegeAdminToken() throws Exception {
        String user = uniq("cadm");
        JsonNode created = post(adminToken, "/api/admin/organisations", Map.of("name", "Creator Test College " + uniq("n"),
                "contactEmail", "c@example.test", "contactPhone", "0123456789", "address", "Main road",
                "collegeAdmin", Map.of("firstName", "Cora", "lastName", "Admin", "email", user + "@example.test", "username", user)), 200);
        String temp = created.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return login(user, PW).get("jwtToken").asText();
    }

    long collegeIdOf(String adminTok) throws Exception {
        return get(adminTok, "/api/org/profile", 200).get("id").asLong();
    }

    Person newTeacher(String adminTok) throws Exception {
        long dept = post(adminTok, "/api/org/departments", Map.of("name", "Dept " + uniq("d")), 200).get("id").asLong();
        String user = uniq("tea");
        JsonNode r = post(adminTok, "/api/org/members", Map.of("firstName", "Tea", "lastName", "Cher", "email", user + "@example.test",
                "username", user, "role", "TEACHER", "departmentIds", List.of(dept)), 200);
        String temp = r.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return new Person(user, user + "@example.test", login(user, PW).get("jwtToken").asText());
    }

    // ------------------------------------------------------------------ 1. the whole creator journey

    @Test
    void becomeCreatorEditProfileChangeSlugAndRedirect() throws Exception {
        Person p = register("priya");
        String slug = slug("priya-sharma");

        // slug helpers (login required)
        get(null, "/api/creators/slug-suggestion?name=Priya", 401);
        JsonNode sug = get(p.token(), "/api/creators/slug-suggestion?name=Priya_Sharma_" + run, 200);
        assertThat(sug.get("slug").asText()).isEqualTo("priya-sharma-" + run);
        assertThat(sug.get("available").asBoolean()).isTrue();
        assertThat(get(p.token(), "/api/creators/slug-suggestion?name=Admin", 200).get("slug").asText()).isEqualTo("admin-2");
        assertThat(get(p.token(), "/api/creators/slug-available?slug=" + slug, 200).get("available").asBoolean()).isTrue();
        JsonNode reserved = get(p.token(), "/api/creators/slug-available?slug=admin", 200);
        assertThat(reserved.get("available").asBoolean()).isFalse();
        assertThat(reserved.get("reason").asText()).isEqualTo("RESERVED");
        assertThat(get(p.token(), "/api/creators/slug-available?slug=ab", 200).get("reason").asText()).isEqualTo("INVALID");
        assertThat(get(p.token(), "/api/creators/slug-available?slug=Bad_Slug", 200).get("reason").asText()).isEqualTo("INVALID");

        // validation on create: nothing is created
        post(null, "/api/me/creator", Map.of("displayName", "X", "slug", slug), 401);
        JsonNode bad = post(p.token(), "/api/me/creator", Map.of("displayName", " ", "slug", "a--b"), 400);
        assertThat(errorCode(bad)).isEqualTo("VALIDATION_FAILED");
        assertThat(bad.at("/error/fields/displayName").isTextual()).isTrue();
        assertThat(bad.at("/error/fields/slug").isTextual()).isTrue();
        post(p.token(), "/api/me/creator", Map.of("displayName", "Priya", "slug", "login"), 400);
        assertThat(errorCode(get(null, "/api/public/creators/" + slug, 404))).isEqualTo("NOT_FOUND");

        // become a creator: active at once, token already inside the new workspace
        JsonNode created = post(p.token(), "/api/me/creator", Map.of("displayName", "Priya Sharma", "slug", slug), 200);
        long orgId = created.get("organisationId").asLong();
        assertThat(created.get("slug").asText()).isEqualTo(slug);
        String t = created.get("jwtToken").asText();
        JsonNode me = me(t);
        assertThat(me.get("activeOrganisationId").asLong()).isEqualTo(orgId);
        assertThat(me.at("/memberships/0/role").asText()).isEqualTo("CREATOR");
        assertThat(me.at("/memberships/0/organisationType").asText()).isEqualTo("INDIVIDUAL");
        assertThat(me.at("/memberships/0/organisationSlug").asText()).isEqualTo(slug);
        assertThat(me.at("/memberships/0/status").asText()).isEqualTo("ACTIVE");
        assertThat(me.at("/memberships/0/organisationStatus").asText()).isEqualTo("ACTIVE");
        assertThat(me.at("/memberships/0/departments").size()).isZero();

        // a later login lands in the creator workspace (the only active one) and lists it for the switcher
        JsonNode again = login(p.username(), PW);
        assertThat(again.get("activeOrganisationId").asLong()).isEqualTo(orgId);
        assertThat(again.at("/memberships/0/organisationType").asText()).isEqualTo("INDIVIDUAL");
        assertThat(again.at("/memberships/0/organisationSlug").asText()).isEqualTo(slug);

        // exactly one workspace per person
        JsonNode dup = post(t, "/api/me/creator", Map.of("displayName", "Second", "slug", slug("second")), 409);
        assertThat(errorCode(dup)).isEqualTo("ALREADY_CREATOR");

        // fresh profile: only the display name
        JsonNode prof = get(t, "/api/creator/profile", 200);
        assertThat(prof.get("slug").asText()).isEqualTo(slug);
        assertThat(prof.get("publicPath").asText()).isEqualTo("/creator/" + slug);
        assertThat(prof.get("displayName").asText()).isEqualTo("Priya Sharma");
        assertThat(prof.get("bio").isNull()).isTrue();
        assertThat(prof.get("photoUrl").isNull()).isTrue();
        assertThat(prof.get("subjects").size()).isZero();
        assertThat(prof.get("canChangeSlug").asBoolean()).isTrue();
        assertThat(prof.get("slugNextChangeAt").isNull()).isTrue();
        assertThat(prof.get("memberSince").asText()).matches("\\d{4}-\\d{2}-\\d{2}");

        // profile validation: every problem comes back together
        Map<String, Object> badProfile = profileBody("  ");
        badProfile.put("bio", "x".repeat(1001));
        badProfile.put("qualifications", "q".repeat(501));
        badProfile.put("subjects", Collections.nCopies(11, "S").stream().map(s -> s + seq.incrementAndGet()).toList());
        badProfile.put("links", Map.of("website", "http://example.com", "youtube", "https://vimeo.com/x", "linkedin", "https://evil.com/linkedin.com"));
        badProfile.put("photoKey", "00000000-0000-0000-0000-000000000000.png");
        JsonNode e = put(t, "/api/creator/profile", badProfile, 400).at("/error/fields");
        for (String f : List.of("displayName", "bio", "qualifications", "subjects", "links.website", "links.youtube", "links.linkedin", "photoKey")) {
            assertThat(e.path(f).isTextual()).as(f).isTrue();
        }
        put(t, "/api/creator/profile", "{bad json", 400);

        // a valid edit with an own photo
        String photo = uploadPhoto(t);
        Map<String, Object> body = profileBody("Priya S.");
        body.put("photoKey", photo);
        JsonNode saved = put(t, "/api/creator/profile", body, 200);
        assertThat(saved.get("displayName").asText()).isEqualTo("Priya S.");
        assertThat(saved.get("photoUrl").asText()).isEqualTo("/api/public/media/" + photo);
        assertThat(saved.get("subjects").toString()).isEqualTo("[\"Maths\",\"Statistics\"]");
        assertThat(get(t, "/api/creator/profile", 200).at("/links/youtube").asText()).isEqualTo("https://www.youtube.com/@me");

        // the public page shows only public fields
        JsonNode pub = get(null, "/api/public/creators/" + slug, 200);
        assertThat(pub.fieldNames()).toIterable().containsExactlyInAnyOrder("slug", "displayName", "bio", "photoUrl",
                "qualifications", "subjects", "links", "memberSince");
        assertThat(pub.get("displayName").asText()).isEqualTo("Priya S.");
        assertThat(pub.get("bio").asText()).startsWith("I teach");
        assertThat(pub.get("photoUrl").asText()).isEqualTo("/api/public/media/" + photo);
        assertThat(pub.at("/links/website").asText()).isEqualTo("https://example.com/me");
        assertThat(pub.get("memberSince").asText()).matches("\\d{4}-\\d{2}-\\d{2}");
        String raw = pub.toString().toLowerCase();
        assertThat(raw).doesNotContain(p.email().toLowerCase()).doesNotContain(p.username().toLowerCase()).doesNotContain("userid")
                .doesNotContain("organisationid").doesNotContain("\"id\"").doesNotContain("email");
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/public/media/" + photo)).andReturn().getResponse().getStatus()).isEqualTo(200);
        // upper-case links resolve too
        get(null, "/api/public/creators/" + slug.toUpperCase(), 200);

        // slug change: first change is free, old link redirects
        String slug2 = slug("priya-maths");
        assertThat(put(t, "/api/creator/slug", Map.of("slug", slug2), 200).get("slug").asText()).isEqualTo(slug2);
        JsonNode after = get(t, "/api/creator/profile", 200);
        assertThat(after.get("publicPath").asText()).isEqualTo("/creator/" + slug2);
        assertThat(after.get("canChangeSlug").asBoolean()).isFalse();
        assertThat(after.get("slugNextChangeAt").asText()).matches("\\d{4}-\\d{2}-\\d{2}");
        JsonNode redirect = get(null, "/api/public/creators/" + slug, 200);
        assertThat(redirect.fieldNames()).toIterable().containsExactly("redirectTo");
        assertThat(redirect.get("redirectTo").asText()).isEqualTo(slug2);
        assertThat(get(null, "/api/public/creators/" + slug2, 200).get("displayName").asText()).isEqualTo("Priya S.");
        assertThat(me(t).at("/memberships/0/organisationSlug").asText()).isEqualTo(slug2);

        // a second change inside 30 days is refused with the next allowed day
        JsonNode soon = put(t, "/api/creator/slug", Map.of("slug", slug("priya-other")), 409);
        assertThat(errorCode(soon)).isEqualTo("SLUG_CHANGE_TOO_SOON");
        assertThat(soon.at("/error/data/nextChangeAt").asText()).isEqualTo(after.get("slugNextChangeAt").asText());

        // another person cannot take the old link (or the current one)
        Person other = register("other");
        assertThat(get(other.token(), "/api/creators/slug-available?slug=" + slug, 200).get("reason").asText()).isEqualTo("TAKEN");
        JsonNode taken = post(other.token(), "/api/me/creator", Map.of("displayName", "Other", "slug", slug), 409);
        assertThat(errorCode(taken)).isEqualTo("SLUG_TAKEN");
        assertThat(errorCode(post(other.token(), "/api/me/creator", Map.of("displayName", "Other", "slug", slug2), 409))).isEqualTo("SLUG_TAKEN");
        assertThat(count("select count(*) from creator_slug_history where old_slug = ? and organisation_id = ?", slug, orgId)).isEqualTo(1);

        // 31 days later the creator may change again; both old links redirect to the newest
        jdbc.update("update creator_profile set slug_changed_at = now() - interval '31 days' where organisation_id = ?", orgId);
        String slug3 = slug("priya-final");
        put(t, "/api/creator/slug", Map.of("slug", slug3), 200);
        assertThat(get(null, "/api/public/creators/" + slug, 200).get("redirectTo").asText()).isEqualTo(slug3);
        assertThat(get(null, "/api/public/creators/" + slug2, 200).get("redirectTo").asText()).isEqualTo(slug3);

        // the same link, a bad link and a reserved link are 400
        jdbc.update("update creator_profile set slug_changed_at = null where organisation_id = ?", orgId);
        assertThat(put(t, "/api/creator/slug", Map.of("slug", slug3), 400).at("/error/fields/slug").isTextual()).isTrue();
        assertThat(put(t, "/api/creator/slug", Map.of("slug", "ab"), 400).at("/error/fields/slug").isTextual()).isTrue();
        assertThat(put(t, "/api/creator/slug", Map.of("slug", "support"), 400).at("/error/fields/slug").isTextual()).isTrue();
        // the owner may take back one of their own old links; it stops being a redirect
        put(t, "/api/creator/slug", Map.of("slug", slug), 200);
        assertThat(get(null, "/api/public/creators/" + slug, 200).get("displayName").asText()).isEqualTo("Priya S.");
        assertThat(count("select count(*) from creator_slug_history where old_slug = ?", slug)).isZero();
        assertThat(get(null, "/api/public/creators/" + slug3, 200).get("redirectTo").asText()).isEqualTo(slug);

        // audit rows and the welcome email
        assertThat(audit("CREATOR_CREATED", orgId)).isEqualTo(1);
        assertThat(audit("CREATOR_PROFILE_UPDATED", orgId)).isEqualTo(1);
        assertThat(audit("CREATOR_SLUG_CHANGED", orgId)).isEqualTo(3);
        Map<String, Object> mail = jdbc.queryForMap("select to_address, subject, body_text, body_html, status, organisation_id from email_outbox "
                + "where template = 'creator-welcome' and dedupe_key = ?", "creator-welcome:" + orgId);
        assertThat(mail.get("to_address")).isEqualTo(p.email());
        assertThat(mail.get("status")).isEqualTo("QUEUED");
        assertThat(((Number) mail.get("organisation_id")).longValue()).isEqualTo(orgId);
        assertThat((String) mail.get("body_text")).contains("Hello Pri,").contains("https://quiz.example/creator/" + slug).doesNotContain("{{");
        assertThat((String) mail.get("body_html")).contains("href=\"https://quiz.example/creator/" + slug + "\"");
        assertThat(count("select count(*) from email_outbox where template = 'creator-welcome' and organisation_id = ?", orgId)).isEqualTo(1);
    }

    // ------------------------------------------------------------------ 2. roles: who may become a creator

    @Test
    void collegeTeacherCanAlsoBecomeCreatorAndSwitchBetweenWorkspaces() throws Exception {
        String collegeAdmin = newCollegeAdminToken();
        long collegeId = collegeIdOf(collegeAdmin);
        Person teacher = newTeacher(collegeAdmin);
        JsonNode first = login(teacher.username(), PW);
        assertThat(first.get("activeOrganisationId").asLong()).isEqualTo(collegeId);
        get(first.get("jwtToken").asText(), "/api/creator/profile", 403); // a college token has no creator authority

        String slug = slug("teacher-maths");
        JsonNode created = post(teacher.token(), "/api/me/creator", Map.of("displayName", "Teacher Maths", "slug", slug), 200);
        long creatorOrg = created.get("organisationId").asLong();
        assertThat(creatorOrg).isNotEqualTo(collegeId);

        // two active workspaces: login no longer picks one, both are listed for the switcher
        JsonNode l = login(teacher.username(), PW);
        assertThat(l.get("activeOrganisationId").isNull()).isTrue();
        Map<String, String> types = new HashMap<>();
        l.get("memberships").forEach(m -> types.put(m.get("organisationType").asText(), m.get("role").asText()));
        assertThat(types).containsEntry("COLLEGE", "TEACHER").containsEntry("INDIVIDUAL", "CREATOR");

        // switch to the college: teacher powers, no creator powers
        String college = post(teacher.token(), "/api/auth/switch-organisation", switchTo(collegeId), 200).get("jwtToken").asText();
        get(college, "/api/org/profile", 200);
        get(college, "/api/creator/profile", 403);
        // switch to the creator workspace: creator powers, no college powers
        String creator = post(college, "/api/auth/switch-organisation", switchTo(creatorOrg), 200).get("jwtToken").asText();
        assertThat(get(creator, "/api/creator/profile", 200).get("slug").asText()).isEqualTo(slug);
        get(creator, "/api/org/profile", 403);
        get(creator, "/api/org/members", 403);
        // a token without a workspace has no creator powers either
        String none = post(creator, "/api/auth/switch-organisation", switchTo(null), 200).get("jwtToken").asText();
        get(none, "/api/creator/profile", 403);
        // nobody can switch into somebody else's creator workspace
        Creator someone = newCreator("stranger");
        post(teacher.token(), "/api/auth/switch-organisation", switchTo(someone.orgId()), 403);
    }

    @Test
    void platformAdminCannotBecomeCreator() throws Exception {
        JsonNode r = post(adminToken, "/api/me/creator", Map.of("displayName", "Admin Creator", "slug", slug("adm")), 409);
        assertThat(errorCode(r)).isEqualTo("PLATFORM_ADMIN_NOT_ALLOWED");
        assertThat(count("select count(*) from organisation where type = 'INDIVIDUAL' and name = 'Admin Creator'")).isZero();
    }

    @Test
    void creatorEndpointsNeedTheCreatorRole() throws Exception {
        Person plain = register("plain");
        get(null, "/api/creator/profile", 401);
        get(plain.token(), "/api/creator/profile", 403);
        put(plain.token(), "/api/creator/profile", profileBody("x"), 403);
        put(plain.token(), "/api/creator/slug", Map.of("slug", slug("nope")), 403);
        assertThat(upload(plain.token(), "a.png", png()).getStatus()).isEqualTo(403);
        assertThat(upload(null, "a.png", png()).getStatus()).isEqualTo(401);
        get(plain.token(), "/api/creator/media", 403);
        get(adminToken, "/api/creator/profile", 403); // the platform admin is not a creator either

        Creator c = newCreator("guard");
        get(c.token(), "/api/admin/creators", 403);
        post(c.token(), "/api/admin/creators/" + c.orgId() + "/suspend", Map.of(), 403);
        post(null, "/api/admin/creators/" + c.orgId() + "/suspend", Map.of(), 401);
        get(c.token(), "/api/admin/media", 403);
        get(c.token(), "/api/org/profile", 403);
    }

    // ------------------------------------------------------------------ 3. suspend and reactivate

    @Test
    void suspendHidesTheCreatorAndReactivateRestoresThem() throws Exception {
        Creator c = newCreator("susp");
        put(c.token(), "/api/creator/profile", profileBody("Suspendable"), 200);
        String movedTo = slug("susp-new");
        put(c.token(), "/api/creator/slug", Map.of("slug", movedTo), 200);
        assertThat(get(null, "/api/public/creators/" + movedTo, 200).get("displayName").asText()).isEqualTo("Suspendable");

        // unknown id and a college id are 404, not a state change
        post(adminToken, "/api/admin/creators/99999999/suspend", Map.of(), 404);
        long collegeId = collegeIdOf(newCollegeAdminToken());
        post(adminToken, "/api/admin/creators/" + collegeId + "/suspend", Map.of(), 404);
        post(adminToken, "/api/admin/creators/" + c.orgId() + "/reactivate", null, 409); // ACTIVE cannot be reactivated

        JsonNode s = post(adminToken, "/api/admin/creators/" + c.orgId() + "/suspend", Map.of("reason", "Spam"), 200);
        assertThat(s.get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(s.get("statusReason").asText()).isEqualTo("Spam");
        post(adminToken, "/api/admin/creators/" + c.orgId() + "/suspend", Map.of(), 409); // already suspended

        // public page and the old link are unavailable; creator tools are closed
        assertThat(errorCode(get(null, "/api/public/creators/" + movedTo, 404))).isEqualTo("CREATOR_UNAVAILABLE");
        assertThat(errorCode(get(null, "/api/public/creators/" + c.slug(), 404))).isEqualTo("CREATOR_UNAVAILABLE");
        get(c.token(), "/api/creator/profile", 403);
        put(c.token(), "/api/creator/profile", profileBody("Still me"), 403);
        put(c.token(), "/api/creator/slug", Map.of("slug", slug("while-susp")), 403);
        assertThat(upload(c.token(), "a.png", png()).getStatus()).isEqualTo(403);
        // login still works; the switcher shows the workspace as SUSPENDED and switching into it is refused
        JsonNode l = login(c.owner().username(), PW);
        assertThat(l.get("activeOrganisationId").isNull()).isTrue();
        assertThat(l.at("/memberships/0/organisationStatus").asText()).isEqualTo("SUSPENDED");
        post(l.get("jwtToken").asText(), "/api/auth/switch-organisation", switchTo(c.orgId()), 403);
        // the suspended creator's link stays reserved
        assertThat(get(register("squat").token(), "/api/creators/slug-available?slug=" + movedTo, 200).get("reason").asText()).isEqualTo("TAKEN");
        // listed under SUSPENDED
        JsonNode list = get(adminToken, "/api/admin/creators?status=SUSPENDED&q=" + movedTo, 200);
        assertThat(list.at("/items/0/status").asText()).isEqualTo("SUSPENDED");
        assertThat(list.at("/items/0/id").asLong()).isEqualTo(c.orgId());

        JsonNode r = post(adminToken, "/api/admin/creators/" + c.orgId() + "/reactivate", null, 200);
        assertThat(r.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(r.get("statusReason").isNull()).isTrue();
        assertThat(get(null, "/api/public/creators/" + movedTo, 200).get("displayName").asText()).isEqualTo("Suspendable");
        assertThat(get(null, "/api/public/creators/" + c.slug(), 200).get("redirectTo").asText()).isEqualTo(movedTo);
        assertThat(get(c.token(), "/api/creator/profile", 200).get("slug").asText()).isEqualTo(movedTo);

        assertThat(audit("CREATOR_SUSPENDED", c.orgId())).isEqualTo(1);
        assertThat(audit("CREATOR_REACTIVATED", c.orgId())).isEqualTo(1);
    }

    // ------------------------------------------------------------------ 4. media isolation

    @Test
    void creatorMediaIsPrivateToItsOwner() throws Exception {
        Creator a = newCreator("mediaa");
        Creator b = newCreator("mediab");
        String keyA = uploadPhoto(a.token());
        String keyB = uploadPhoto(b.token());

        assertThat(keys(get(a.token(), "/api/creator/media", 200))).containsExactly(keyA);
        assertThat(keys(get(b.token(), "/api/creator/media", 200))).containsExactly(keyB);

        // B cannot use A's image as a profile photo
        Map<String, Object> body = profileBody("B");
        body.put("photoKey", keyA);
        assertThat(put(b.token(), "/api/creator/profile", body, 400).at("/error/fields/photoKey").isTextual()).isTrue();
        body.put("photoKey", keyB);
        put(b.token(), "/api/creator/profile", body, 200);

        // the platform admin library does not show creator uploads, and admin uploads still have no owner
        assertThat(keys(get(adminToken, "/api/admin/media?limit=100", 200))).doesNotContain(keyA, keyB);
        assertThat(count("select count(*) from media_asset where storage_key = ? and organisation_id = ?", keyA, a.orgId())).isEqualTo(1);
        assertThat(audit("MEDIA_UPLOADED", a.orgId())).isEqualTo(1);
        MockHttpServletResponse adminUpload = mvc.perform(multipart("/api/admin/media").file(new MockMultipartFile("file", "x.png", "image/png", png()))
                .header("Authorization", "Bearer " + adminToken)).andReturn().getResponse();
        assertThat(adminUpload.getStatus()).isEqualTo(200);
        String adminKey = json.readTree(adminUpload.getContentAsString()).get("storageKey").asText();
        assertThat(count("select count(*) from media_asset where storage_key = ? and organisation_id is null", adminKey)).isEqualTo(1);
        assertThat(keys(get(adminToken, "/api/admin/media?limit=100", 200))).contains(adminKey);
        assertThat(keys(get(a.token(), "/api/creator/media", 200))).doesNotContain(adminKey);
        // B cannot use the admin image as a photo either
        body.put("photoKey", adminKey);
        put(b.token(), "/api/creator/profile", body, 400);

        // same image rules as admin media: SVG, text, fake PNG, empty and oversize files are refused
        assertThat(upload(a.token(), "x.svg", "<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(StandardCharsets.UTF_8)).getStatus()).isEqualTo(400);
        assertThat(upload(a.token(), "x.png", "hello".getBytes(StandardCharsets.UTF_8)).getStatus()).isEqualTo(400);
        assertThat(upload(a.token(), "x.png", new byte[0]).getStatus()).isEqualTo(400);
        byte[] big = new byte[2 * 1024 * 1024 + 10];
        System.arraycopy(png(), 0, big, 0, 8);
        assertThat(upload(a.token(), "big.png", big).getStatus()).isEqualTo(400);

        // cursor paging over the creator's own media: newest first, no duplicates
        for (int i = 0; i < 2; i++) uploadPhoto(a.token());
        JsonNode p1 = get(a.token(), "/api/creator/media?limit=2", 200);
        assertThat(p1.get("items").size()).isEqualTo(2);
        JsonNode p2 = get(a.token(), "/api/creator/media?limit=2&cursor=" + p1.get("nextCursor").asLong(), 200);
        assertThat(p2.get("items").size()).isEqualTo(1);
        assertThat(p2.get("nextCursor").isNull()).isTrue();
        List<String> all = new ArrayList<>(keys(p1));
        all.addAll(keys(p2));
        assertThat(all).doesNotHaveDuplicates().hasSize(3).contains(keyA);
        get(a.token(), "/api/creator/media?limit=0", 400);
    }

    // ------------------------------------------------------------------ 5. admin list

    @Test
    void adminCreatorListIsFilterableAndCursorBased() throws Exception {
        String tag = "lst" + run + seq.incrementAndGet();
        List<Creator> made = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Person p = register(tag);
            String s = slug(tag);
            JsonNode r = post(p.token(), "/api/me/creator", Map.of("displayName", "List Creator " + i, "slug", s), 200);
            made.add(new Creator(p, r.get("organisationId").asLong(), s, r.get("jwtToken").asText()));
        }
        // by owner username fragment, newest first, two per page
        JsonNode p1 = get(adminToken, "/api/admin/creators?q=" + tag + "&limit=2", 200);
        assertThat(p1.get("items").size()).isEqualTo(2);
        assertThat(p1.at("/items/0/id").asLong()).isEqualTo(made.get(2).orgId());
        assertThat(p1.at("/items/0/ownerUsername").asText()).isEqualTo(made.get(2).owner().username());
        assertThat(p1.at("/items/0/ownerEmail").asText()).isEqualTo(made.get(2).owner().email());
        assertThat(p1.at("/items/0/slug").asText()).isEqualTo(made.get(2).slug());
        assertThat(p1.at("/items/0/displayName").asText()).isEqualTo("List Creator 2");
        assertThat(p1.at("/items/0/status").asText()).isEqualTo("ACTIVE");
        assertThat(p1.at("/items/0/createdAt").isTextual()).isTrue();
        JsonNode p2 = get(adminToken, "/api/admin/creators?q=" + tag + "&limit=2&cursor=" + p1.get("nextCursor").asLong(), 200);
        assertThat(p2.get("items").size()).isEqualTo(1);
        assertThat(p2.at("/items/0/id").asLong()).isEqualTo(made.get(0).orgId());
        assertThat(p2.get("nextCursor").isNull()).isTrue();
        // by owner email, by link, by status
        assertThat(get(adminToken, "/api/admin/creators?q=" + made.get(1).owner().email(), 200).get("items").size()).isEqualTo(1);
        assertThat(get(adminToken, "/api/admin/creators?q=" + made.get(1).slug(), 200).get("items").size()).isEqualTo(1);
        assertThat(get(adminToken, "/api/admin/creators?status=SUSPENDED&q=" + tag, 200).get("items").size()).isZero();
        get(adminToken, "/api/admin/creators?status=NOPE", 400);
        get(adminToken, "/api/admin/creators?limit=101", 400);

        // creators never appear in the college list (and the college list keeps working)
        newCollegeAdminToken();
        JsonNode colleges = get(adminToken, "/api/admin/organisations?limit=100", 200);
        assertThat(colleges.get("items").size()).isPositive();
        colleges.get("items").forEach(o -> assertThat(o.get("type").asText()).isEqualTo("COLLEGE"));
    }

    // ------------------------------------------------------------------ 6. schema safety net

    @Test
    void databaseRefusesASecondCreatorWorkspaceForOnePerson() throws Exception {
        Creator c = newCreator("dbguard");
        Long userId = jdbc.queryForObject("select user_id from users where username = ?", Long.class, c.owner().username());
        Long org2 = jdbc.queryForObject("insert into organisation (type, name, slug, status) values ('INDIVIDUAL', 'dup', ?, 'ACTIVE') returning id",
                Long.class, slug("dbdup"));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.dao.DuplicateKeyException.class, () ->
                jdbc.update("insert into membership (user_id, organisation_id, role, status) values (?, ?, 'CREATOR', 'ACTIVE')", userId, org2));
    }
}
