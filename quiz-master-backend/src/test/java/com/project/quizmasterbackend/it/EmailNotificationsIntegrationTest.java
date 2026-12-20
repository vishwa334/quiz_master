package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.email.EmailDispatcher;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.AuthTokenService;
import com.project.quizmasterbackend.services.ExamReminderService;
import org.junit.jupiter.api.AfterEach;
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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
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
 * Phase 10 (email and notifications) end to end on the real PostgreSQL schema "it_test" with real JWTs: forgot and reset password, email
 * verification and the soft/required setting, notification preferences, editable templates, the exam emails (assigned, scheduled,
 * reminders at 24 h and 1 h, cancelled, receipt), PDF attachments built at send time, and the public contact form.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username=",
        "app.public-base-url=https://quiz.example",
        "app.public.verify-rate-per-minute=100000"
})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EmailNotificationsIntegrationTest {

    static final String PW = "Passw0rd!2026";
    static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired EmailDispatcher dispatcher;
    @Autowired ExamReminderService reminders;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    final AtomicInteger seq = new AtomicInteger();
    String adminToken;

    record Person(String username, String token) {}
    record College(long id, Person admin) {}
    record Member(String token, long userId, String email, String username) {}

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

    /** The platform settings and templates are shared by every test: always put them back. */
    @AfterEach
    void restoreSettings() throws Exception {
        put(adminToken, "/api/admin/notification-settings", Map.of("requireVerifiedEmailToAttempt", false,
                "examReminderOffsets", List.of("PT24H", "PT1H"), "contactFormEnabled", true), 200);
        delete(adminToken, "/api/admin/email-templates/exam-reminder", 200); // also empties the template cache
        jdbc.update("delete from email_template");
    }

    // ------------------------------------------------------------------ helpers

    String uniq(String prefix) {
        return prefix + run + seq.incrementAndGet();
    }

    /** A fresh address for the rate limits, which count per remote address. */
    String ip() {
        return "10." + (seq.incrementAndGet() % 250) + "." + (Math.abs(run.hashCode()) % 250) + "." + (1 + seq.incrementAndGet() % 250);
    }

    MockHttpServletResponse raw(HttpMethod method, String token, String url, Object body, String remoteAddr) throws Exception {
        MockHttpServletRequestBuilder b = request(method, url);
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (remoteAddr != null) b.with(r -> {
            r.setRemoteAddr(remoteAddr);
            return r;
        });
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json.writeValueAsString(body));
        return mvc.perform(b).andReturn().getResponse();
    }

    JsonNode send(HttpMethod method, String token, String url, Object body, String remoteAddr, int expected) throws Exception {
        MockHttpServletResponse res = raw(method, token, url, body, remoteAddr);
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as("%s %s -> %s", method, url, text).isEqualTo(expected);
        return text.isBlank() ? json.createObjectNode() : json.readTree(text);
    }

    JsonNode get(String tok, String url, int status) throws Exception { return send(HttpMethod.GET, tok, url, null, null, status); }
    JsonNode post(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.POST, tok, url, body, null, status); }
    JsonNode postFrom(String ip, String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.POST, tok, url, body, ip, status); }
    JsonNode put(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.PUT, tok, url, body, null, status); }
    JsonNode patch(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.PATCH, tok, url, body, null, status); }
    JsonNode delete(String tok, String url, int status) throws Exception { return send(HttpMethod.DELETE, tok, url, null, null, status); }

    JsonNode login(String identifier, String password) throws Exception {
        return post(null, "/api/login", Map.of("username", identifier, "password", password), 200);
    }

    String code(JsonNode body) {
        return body.path("error").path("code").asText();
    }

    int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    String str(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    /** Mails of one template to one address. */
    int mails(String template, String to) {
        return count("select count(*) from email_outbox where template = ? and to_address = ?", template, to);
    }

    int mailsWithKey(String keyPrefix) {
        return count("select count(*) from email_outbox where dedupe_key like ?", keyPrefix + "%");
    }

    /** The one-time token inside the newest mail of the template to the address (read before the dispatcher redacts it). */
    String tokenIn(String template, String to) {
        String body = str("select body_text from email_outbox where template = ? and to_address = ? order by id desc limit 1", template, to);
        Matcher m = TOKEN.matcher(body);
        assertThat(m.find()).as("token link in %s", body).isTrue();
        return m.group(1);
    }

    java.sql.Timestamp testStart;

    @org.junit.jupiter.api.BeforeEach
    void markTestStart() {
        testStart = jdbc.queryForObject("select now()", java.sql.Timestamp.class);
    }

    /** Sends everything that is due until the mail is SENT (the dispatcher takes a limited batch per run). */
    void dispatchUntilSent(long outboxId) {
        // Mails left waiting by earlier tests and classes in the shared schema would use up the dispatcher's batches first: park them (only this mail matters here).
        jdbc.update("update email_outbox set status = 'CANCELLED' where status = 'QUEUED' and created_at < ?", testStart);
        for (int i = 0; i < 30; i++) {
            dispatcher.runOnce();
            if ("SENT".equals(str("select status from email_outbox where id = ?", outboxId))) return;
        }
        throw new AssertionError("mail " + outboxId + " was not sent: " + str("select status from email_outbox where id = ?", outboxId));
    }

    College newCollege() throws Exception {
        String user = uniq("cadm");
        JsonNode created = post(adminToken, "/api/admin/organisations", Map.of("name", "Notify College " + uniq("n"),
                "contactEmail", "c@example.test", "contactPhone", "0123456789", "address", "Main road",
                "collegeAdmin", Map.of("firstName", "Cora", "lastName", "Admin", "email", user + "@example.test", "username", user)), 200);
        String temp = created.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return new College(created.at("/organisation/id").asLong(), new Person(user, login(user, PW).get("jwtToken").asText()));
    }

    long newDept(College c) throws Exception {
        return post(c.admin().token(), "/api/org/departments", Map.of("name", "Dept " + uniq("d")), 200).get("id").asLong();
    }

    Member member(College c, String role, Long... depts) throws Exception {
        String user = uniq(role.toLowerCase().substring(0, 3));
        Map<String, Object> body = new HashMap<>(Map.of("firstName", "Mem", "lastName", "Ber", "email", user + "@example.test",
                "username", user, "role", role, "departmentIds", List.of(depts)));
        if (role.equals("STUDENT")) body.put("registrationNo", "R" + uniq("r"));
        JsonNode r = post(c.admin().token(), "/api/org/members", body, 200);
        String temp = r.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        long userId = jdbc.queryForObject("select user_id from users where username = ?", Long.class, user);
        return new Member(login(user, PW).get("jwtToken").asText(), userId, user + "@example.test", user);
    }

    Member registerUser() throws Exception {
        String user = uniq("stu");
        post(null, "/api/register", Map.of("firstName", "Stu", "lastName", "Dent", "username", user, "password", PW, "email", user + "@example.test"), 200);
        long userId = jdbc.queryForObject("select user_id from users where username = ?", Long.class, user);
        return new Member(login(user, PW).get("jwtToken").asText(), userId, user + "@example.test", user);
    }

    static Map<String, Object> opt(String text, boolean correct) {
        return Map.of("text", text, "correct", correct);
    }

    static Map<String, Object> sc(String text, String marks) {
        return Map.of("type", "SINGLE_CHOICE", "content", text, "marks", new BigDecimal(marks), "explanation", "Because Beta",
                "options", List.of(opt("Alpha", false), opt("Beta", true), opt("Gamma", false)));
    }

    /** A published quiz of the college assigned to the departments; settings are merged into the request. */
    long quiz(String token, List<Long> depts, Map<String, Object> settings) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("title", "Notify " + uniq("q"), "description", "About", "durationMinutes", 30));
        body.putAll(settings);
        long id = post(token, "/api/org/quizzes", body, 200).get("id").asLong();
        for (Map<String, Object> q : List.of(sc("R1", "5"), sc("R2", "5"))) post(token, "/api/org/quizzes/" + id + "/questions/new", q, 200);
        if (depts != null) post(token, "/api/org/quizzes/" + id + "/assignments", Map.of("departmentIds", depts), 200);
        post(token, "/api/org/quizzes/" + id + "/publish", null, 200);
        return id;
    }

    static JsonNode question(JsonNode attempt, String text) {
        for (JsonNode q : attempt.get("questions")) if (q.get("text").asText().equals(text)) return q;
        throw new AssertionError("no question " + text);
    }

    static long optionId(JsonNode q, String text) {
        for (JsonNode o : q.get("options")) if (o.get("text").asText().equals(text)) return o.get("id").asLong();
        throw new AssertionError("no option " + text);
    }

    /** Takes the R1/R2 quiz (both right) and submits: returns the attempt id. */
    long take(Member s, long quiz) throws Exception {
        JsonNode a = post(s.token(), "/api/attempts", Map.of("quizId", quiz), 200);
        long id = a.get("id").asLong();
        for (String text : new String[]{"R1", "R2"}) {
            JsonNode q = question(a, text);
            put(s.token(), "/api/attempts/" + id + "/answers/" + q.get("id").asLong(), Map.of("selectedOptionIds", List.of(optionId(q, "Beta"))), 200);
        }
        post(s.token(), "/api/attempts/" + id + "/submit", null, 200);
        return id;
    }

    // ------------------------------------------------------------------ 1. forgot and reset password

    @Test
    void forgotPasswordAnswersTheSameForKnownAndUnknownAccounts() throws Exception {
        Member known = registerUser();
        String ip = ip();
        MockHttpServletResponse a = raw(HttpMethod.POST, null, "/api/auth/forgot-password", Map.of("usernameOrEmail", known.username()), ip);
        MockHttpServletResponse b = raw(HttpMethod.POST, null, "/api/auth/forgot-password", Map.of("usernameOrEmail", "nobody" + uniq("x")), ip);
        MockHttpServletResponse c = raw(HttpMethod.POST, null, "/api/auth/forgot-password", Map.of("usernameOrEmail", known.email()), ip);
        assertThat(a.getStatus()).isEqualTo(202);
        assertThat(b.getStatus()).isEqualTo(202);
        assertThat(c.getStatus()).isEqualTo(202);
        assertThat(b.getContentAsString()).isEqualTo(a.getContentAsString());
        assertThat(c.getContentAsString()).isEqualTo(a.getContentAsString());
        assertThat(a.getHeader("Cache-Control")).contains("no-store");
        assertThat(mails("password-reset", known.email())).isEqualTo(2); // by username and by address; the unknown name got nothing
        assertThat(count("select count(*) from email_outbox where template = 'password-reset' and to_address like 'nobody%'")).isZero();
    }

    @Test
    void forgotPasswordIsLimitedPerAddressAndPerAccountName() throws Exception {
        String ip = ip();
        for (int i = 0; i < 5; i++) postFrom(ip, null, "/api/auth/forgot-password", Map.of("usernameOrEmail", "nobody" + uniq("l")), 202);
        assertThat(code(postFrom(ip, null, "/api/auth/forgot-password", Map.of("usernameOrEmail", "nobody" + uniq("l")), 429))).isEqualTo("RATE_LIMITED");

        // another address but the same account name keeps counting: one account cannot be flooded from many addresses
        String name = "target" + uniq("t");
        for (int i = 0; i < 5; i++) postFrom(ip(), null, "/api/auth/forgot-password", Map.of("usernameOrEmail", name), 202);
        assertThat(code(postFrom(ip(), null, "/api/auth/forgot-password", Map.of("usernameOrEmail", name.toUpperCase()), 429))).isEqualTo("RATE_LIMITED");
    }

    @Test
    void aResetLinkWorksOnceChangesThePasswordAndOnlyTheHashIsStored() throws Exception {
        Member u = registerUser();
        postFrom(ip(), null, "/api/auth/forgot-password", Map.of("usernameOrEmail", u.username()), 202);
        String token = tokenIn("password-reset", u.email());

        // only the SHA-256 of the token is stored
        assertThat(count("select count(*) from auth_token where token_hash = ?", AuthTokenService.hash(token))).isEqualTo(1);
        assertThat(count("select count(*) from auth_token where trim(token_hash) = ?", token)).isZero();
        assertThat(str("select purpose from auth_token where token_hash = ?", AuthTokenService.hash(token))).isEqualTo("PASSWORD_RESET");

        // a weak password is refused and the link stays usable
        assertThat(code(post(null, "/api/auth/reset-password", Map.of("token", token, "newPassword", "short"), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(count("select count(*) from auth_token where token_hash = ? and used_at is null", AuthTokenService.hash(token))).isEqualTo(1);

        String fresh = "N3w-Passw0rd!x";
        post(null, "/api/auth/reset-password", Map.of("token", token, "newPassword", fresh), 200);
        login(u.username(), fresh);
        post(null, "/api/login", Map.of("username", u.username(), "password", PW), 401);
        assertThat(mails("password-changed", u.email())).isEqualTo(1);

        // the link is single use; a made-up token gets the same answer as a used one
        assertThat(code(post(null, "/api/auth/reset-password", Map.of("token", token, "newPassword", "An0ther-Passw0rd!"), 400))).isEqualTo("TOKEN_INVALID");
        assertThat(code(post(null, "/api/auth/reset-password", Map.of("token", "made-up-token", "newPassword", fresh), 400))).isEqualTo("TOKEN_INVALID");

        // after sending, the stored mail no longer holds the link
        long id = jdbc.queryForObject("select id from email_outbox where template = 'password-reset' and to_address = ?", Long.class, u.email());
        dispatchUntilSent(id);
        assertThat(str("select body_html from email_outbox where id = ?", id)).doesNotContain(token);
        assertThat(str("select body_text from email_outbox where id = ?", id)).doesNotContain(token);
    }

    @Test
    void aNewResetLinkCancelsTheOlderOneAndAnExpiredLinkIsRefused() throws Exception {
        Member u = registerUser();
        postFrom(ip(), null, "/api/auth/forgot-password", Map.of("usernameOrEmail", u.username()), 202);
        String first = tokenIn("password-reset", u.email());
        postFrom(ip(), null, "/api/auth/forgot-password", Map.of("usernameOrEmail", u.username()), 202);
        String second = tokenIn("password-reset", u.email());
        assertThat(second).isNotEqualTo(first);
        assertThat(code(post(null, "/api/auth/reset-password", Map.of("token", first, "newPassword", "N3w-Passw0rd!x"), 400))).isEqualTo("TOKEN_INVALID");

        jdbc.update("update auth_token set expires_at = now() - interval '1 minute' where token_hash = ?", AuthTokenService.hash(second));
        assertThat(code(post(null, "/api/auth/reset-password", Map.of("token", second, "newPassword", "N3w-Passw0rd!x"), 400))).isEqualTo("TOKEN_INVALID");
        login(u.username(), PW); // the old password still works
    }

    // ------------------------------------------------------------------ 2. email verification

    @Test
    void aNewAccountGetsAVerificationLinkAndTheLinkConfirmsTheAddress() throws Exception {
        Member u = registerUser();
        assertThat(get(u.token(), "/api/me", 200).get("emailVerified").asBoolean()).isFalse();
        assertThat(mails("email-verify", u.email())).isEqualTo(1);
        String token = tokenIn("email-verify", u.email());
        assertThat(str("select purpose from auth_token where token_hash = ?", AuthTokenService.hash(token))).isEqualTo("EMAIL_VERIFY");
        // a verify link cannot reset a password
        post(null, "/api/auth/reset-password", Map.of("token", token, "newPassword", "N3w-Passw0rd!x"), 400);

        post(null, "/api/auth/verify-email", Map.of("token", token), 200);
        assertThat(get(u.token(), "/api/me", 200).get("emailVerified").asBoolean()).isTrue();
        assertThat(code(post(null, "/api/auth/verify-email", Map.of("token", token), 400))).isEqualTo("TOKEN_INVALID");
        assertThat(code(post(u.token(), "/api/me/email/verify-request", null, 409))).isEqualTo("ALREADY_VERIFIED");
        post(null, "/api/me/email/verify-request", null, 401);
    }

    @Test
    void aNewLinkCanBeRequestedAFewTimesAnHourAndTheNewestLinkIsTheOnlyOpenOne() throws Exception {
        Member u = registerUser();
        String ip = ip();
        for (int i = 0; i < 3; i++) postFrom(ip, u.token(), "/api/me/email/verify-request", null, 202);
        assertThat(code(postFrom(ip, u.token(), "/api/me/email/verify-request", null, 429))).isEqualTo("RATE_LIMITED");
        assertThat(count("select count(*) from auth_token where user_id = ? and purpose = 'EMAIL_VERIFY' and used_at is null", u.userId())).isEqualTo(1);
    }

    @Test
    void verificationIsSoftByDefaultAndRequiredToStartWhenTheAdminSwitchesItOn() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member s1 = member(a, "STUDENT", d), s2 = member(a, "STUDENT", d), s3 = member(a, "STUDENT", d);
        long quiz = quiz(a.admin().token(), List.of(d), Map.of());
        jdbc.update("update users set email_verified_at = null where user_id in (?, ?)", s1.userId(), s2.userId());

        assertThat(get(adminToken, "/api/admin/notification-settings", 200).get("requireVerifiedEmailToAttempt").asBoolean()).isFalse();
        post(s1.token(), "/api/attempts", Map.of("quizId", quiz), 200); // not verified, and fine by default

        JsonNode settings = put(adminToken, "/api/admin/notification-settings", Map.of("requireVerifiedEmailToAttempt", true,
                "examReminderOffsets", List.of("PT24H", "PT1H"), "contactFormEnabled", true), 200);
        assertThat(settings.get("requireVerifiedEmailToAttempt").asBoolean()).isTrue();
        assertThat(code(post(s2.token(), "/api/attempts", Map.of("quizId", quiz), 409))).isEqualTo("EMAIL_NOT_VERIFIED");
        post(s3.token(), "/api/attempts", Map.of("quizId", quiz), 200); // verified
        // the link lets the student in
        post(s2.token(), "/api/me/email/verify-request", null, 202);
        post(null, "/api/auth/verify-email", Map.of("token", tokenIn("email-verify", s2.email())), 200);
        post(s2.token(), "/api/attempts", Map.of("quizId", quiz), 200);
        assertThat(count("select count(*) from audit_log where action = 'NOTIFICATION_SETTINGS_UPDATED'")).isGreaterThanOrEqualTo(1);
    }

    // ------------------------------------------------------------------ 3. preferences

    @Test
    void aPersonSwitchesOffOnlyTheNonCriticalEmailsAndTheOthersAreLocked() throws Exception {
        Member s = registerUser();
        JsonNode list = get(s.token(), "/api/me/notification-preferences", 200);
        assertThat(list).hasSize(14); // Phase 11 added PAYMENT_NOTICE, Phase 12 LEARNING_NOTICE, Phase 13 EXPORT_NOTICE (all critical)
        long locked = 0;
        for (JsonNode n : list) {
            assertThat(n.get("enabled").asBoolean()).isTrue();
            if (n.get("locked").asBoolean()) {
                locked++;
                assertThat(n.get("reason").asText()).isNotBlank();
            }
        }
        assertThat(locked).isEqualTo(9); // Phase 13 added EXPORT_NOTICE (critical)

        JsonNode after = put(s.token(), "/api/me/notification-preferences", List.of(Map.of("category", "EXAM_REMINDER", "enabled", false)), 200);
        for (JsonNode n : after) assertThat(n.get("enabled").asBoolean()).isEqualTo(!n.get("category").asText().equals("EXAM_REMINDER"));
        assertThat(code(put(s.token(), "/api/me/notification-preferences", List.of(Map.of("category", "PASSWORD_RESET", "enabled", false)), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(put(s.token(), "/api/me/notification-preferences", List.of(Map.of("category", "NOPE", "enabled", false)), 400))).isEqualTo("VALIDATION_FAILED");
        // only my own list: another person is unaffected
        Member other = registerUser();
        for (JsonNode n : get(other.token(), "/api/me/notification-preferences", 200)) assertThat(n.get("enabled").asBoolean()).isTrue();
        get(null, "/api/me/notification-preferences", 401);
    }

    @Test
    void aSwitchedOffEmailIsLoggedAsSkippedAndCriticalEmailsStillArrive() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member off = member(a, "STUDENT", d), on = member(a, "STUDENT", d);
        put(off.token(), "/api/me/notification-preferences", List.of(Map.of("category", "QUIZ_ASSIGNED", "enabled", false),
                Map.of("category", "ATTEMPT_RECEIPT", "enabled", false)), 200);
        long quiz = quiz(a.admin().token(), List.of(d), Map.of("holdResults", true, "passMarks", 5));

        assertThat(count("select count(*) from email_outbox where template = 'quiz-assigned' and to_address = ? and status = 'SKIPPED_PREFERENCE'", off.email())).isEqualTo(1);
        assertThat(count("select count(*) from email_outbox where template = 'quiz-assigned' and to_address = ? and status = 'QUEUED'", on.email())).isEqualTo(1);
        dispatcher.runOnce();
        assertThat(count("select count(*) from email_outbox where template = 'quiz-assigned' and to_address = ? and status = 'SKIPPED_PREFERENCE'", off.email())).isEqualTo(1); // never sent

        take(off, quiz);
        assertThat(count("select count(*) from email_outbox where template = 'attempt-submitted' and to_address = ? and status = 'SKIPPED_PREFERENCE'", off.email())).isEqualTo(1);
        // result-published is critical: it is sent although every optional email is off
        post(a.admin().token(), "/api/org/quizzes/" + quiz + "/results/publish", null, 200);
        assertThat(count("select count(*) from email_outbox where template = 'result-published' and to_address = ? and status in ('QUEUED','SENT')", off.email())).isEqualTo(1);
    }

    // ------------------------------------------------------------------ 4. email templates

    @Test
    void anAdminEditsPreviewsSavesAndResetsATemplateAndNoOneElseCan() throws Exception {
        College a = newCollege();
        Member student = registerUser();
        for (String who : new String[]{a.admin().token(), student.token()}) {
            get(who, "/api/admin/email-templates", 403);
            put(who, "/api/admin/email-templates/exam-reminder", Map.of("subject", "x", "html", "<p>x</p>", "text", "x"), 403);
        }
        get(null, "/api/admin/email-templates", 401);

        JsonNode list = get(adminToken, "/api/admin/email-templates", 200);
        assertThat(list).hasSize(27); // Phase 11 added five payment templates, Phase 12 four learning templates, Phase 13 three (email change notice, platform role change, export ready)
        assertThat(list.toString()).contains("password-reset").contains("result-published").contains("contact-received");
        JsonNode view = get(adminToken, "/api/admin/email-templates/exam-reminder", 200);
        assertThat(view.get("customised").asBoolean()).isFalse();
        assertThat(view.get("defaultHtml").asText()).contains("{{quizTitle}}");
        assertThat(view.get("placeholders").toString()).contains("quizTitle").contains("startsInText");
        get(adminToken, "/api/admin/email-templates/not-a-template", 404);

        // refused: unknown placeholder, script, unsafe link, handler
        String url = "/api/admin/email-templates/exam-reminder";
        String subject = "Marker" + uniq("m") + " {{quizTitle}}";
        assertThat(put(adminToken, url, Map.of("subject", subject, "html", "<p>{{nobody}}</p>", "text", "x"), 400).toString()).contains("nobody");
        put(adminToken, url, Map.of("subject", subject, "html", "<p>x</p><script>alert(1)</script>", "text", "x"), 400);
        put(adminToken, url, Map.of("subject", subject, "html", "<a href=\"javascript:alert(1)\">x</a>", "text", "x"), 400);
        put(adminToken, url, Map.of("subject", subject, "html", "<p onclick=\"x()\">x</p>", "text", "x"), 400);
        post(adminToken, url + "/preview", Map.of("subject", subject, "html", "<script>1</script>", "text", "x"), 400);
        assertThat(count("select count(*) from email_template")).isZero();

        // preview shows sample data and saves nothing
        JsonNode preview = post(adminToken, url + "/preview", Map.of("subject", subject, "html", "<p>See {{quizTitle}}</p>", "text", "See {{quizTitle}}"), 200);
        assertThat(preview.get("subject").asText()).contains("Physics Midterm").doesNotContain("{{");
        assertThat(preview.get("html").asText()).contains("See Physics Midterm");
        assertThat(count("select count(*) from email_template")).isZero();

        // save, then a stale save
        JsonNode saved = put(adminToken, url, Map.of("subject", subject, "html", "<p>See {{quizTitle}}</p>", "text", "See {{quizTitle}}", "version", 0), 200);
        assertThat(saved.get("customised").asBoolean()).isTrue();
        int version = saved.get("version").asInt();
        assertThat(code(put(adminToken, url, Map.of("subject", subject, "html", "<p>Other</p>", "text", "Other", "version", version + 5), 409))).isEqualTo("STALE_TEMPLATE");
        put(adminToken, url, Map.of("subject", subject, "html", "<p>Second {{quizTitle}}</p>", "text", "Second", "version", version), 200);

        // the next email of that kind uses it
        College college = newCollege();
        long d = newDept(college);
        Member s = member(college, "STUDENT", d);
        long quiz = quiz(college.admin().token(), List.of(d), Map.of());
        jdbc.update("update quizzes set starts_at = now() + interval '23 hours', ends_at = now() + interval '30 hours', published_at = now() - interval '3 days' where quiz_id = ?", quiz);
        reminders.runOnce(Instant.now());
        assertThat(str("select subject from email_outbox where template = 'exam-reminder' and to_address = ?", s.email())).startsWith("Marker").contains("Notify");
        assertThat(str("select body_text from email_outbox where template = 'exam-reminder' and to_address = ?", s.email())).contains("Second");

        // history keeps both saves; reset returns to the built-in text and keeps what was removed
        JsonNode history = get(adminToken, url + "/history", 200);
        assertThat(history.get("items").size()).isGreaterThanOrEqualTo(2);
        assertThat(history.at("/items/0/action").asText()).isEqualTo("SAVED");
        JsonNode reset = delete(adminToken, url, 200);
        assertThat(reset.get("customised").asBoolean()).isFalse();
        assertThat(get(adminToken, url + "/history", 200).at("/items/0/action").asText()).isEqualTo("RESET");
        assertThat(count("select count(*) from email_template")).isZero();
        assertThat(count("select count(*) from audit_log where action in ('EMAIL_TEMPLATE_SAVED','EMAIL_TEMPLATE_RESET')")).isGreaterThanOrEqualTo(3);
    }

    // ------------------------------------------------------------------ 5. exam emails

    @Test
    void settingOrChangingTheExamWindowEmailsEachAssignedStudentOncePerChange() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member s1 = member(a, "STUDENT", d), s2 = member(a, "STUDENT", d), outsider = member(a, "STUDENT", newDept(a));
        String admin = a.admin().token();
        long quiz = quiz(admin, List.of(d), Map.of());
        String title = str("select title from quizzes where quiz_id = ?", quiz);
        assertThat(mails("quiz-scheduled", s1.email())).isZero();

        Instant start = Instant.now().plus(Duration.ofDays(3)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        Map<String, Object> edit = new HashMap<>(Map.of("title", title, "description", "About", "durationMinutes", 30,
                "startsAt", start.toString(), "endsAt", start.plus(Duration.ofHours(2)).toString()));
        put(admin, "/api/org/quizzes/" + quiz, edit, 200);
        assertThat(mails("quiz-scheduled", s1.email())).isEqualTo(1);
        assertThat(mails("quiz-scheduled", s2.email())).isEqualTo(1);
        assertThat(mails("quiz-scheduled", outsider.email())).isZero();

        put(admin, "/api/org/quizzes/" + quiz, edit, 200); // the same window again is not a change
        assertThat(mails("quiz-scheduled", s1.email())).isEqualTo(1);
        edit.put("startsAt", start.plus(Duration.ofDays(1)).toString());
        edit.put("endsAt", start.plus(Duration.ofDays(1)).plus(Duration.ofHours(2)).toString());
        put(admin, "/api/org/quizzes/" + quiz, edit, 200); // moving it is: one more each
        assertThat(mails("quiz-scheduled", s1.email())).isEqualTo(2);
        assertThat(mails("quiz-scheduled", s2.email())).isEqualTo(2);
        assertThat(str("select body_text from email_outbox where template = 'quiz-scheduled' and to_address = ? order by id desc limit 1", s1.email())).contains(title);
    }

    @Test
    void withdrawingAnExamEmailsTheAssignedStudentsAndEachWithdrawalOnce() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member s1 = member(a, "STUDENT", d), s2 = member(a, "STUDENT", d);
        String admin = a.admin().token();
        long quiz = quiz(admin, List.of(d), Map.of());

        post(admin, "/api/org/quizzes/" + quiz + "/unpublish", null, 200);
        assertThat(mails("exam-cancelled", s1.email())).isEqualTo(1);
        assertThat(mails("exam-cancelled", s2.email())).isEqualTo(1);

        post(admin, "/api/org/quizzes/" + quiz + "/publish", null, 200);
        post(admin, "/api/org/quizzes/" + quiz + "/unpublish", null, 200); // a second withdrawal is a second event
        assertThat(mails("exam-cancelled", s1.email())).isEqualTo(2);
        assertThat(count("select count(distinct dedupe_key) from email_outbox where template = 'exam-cancelled' and to_address = ?", s1.email())).isEqualTo(2);
    }

    @Test
    void archivingAnExamWithAttemptsEmailsOnlyThoseWhoHaveNotStartedIt() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member started = member(a, "STUDENT", d), waiting = member(a, "STUDENT", d);
        String admin = a.admin().token();
        long quiz = quiz(admin, List.of(d), Map.of());
        take(started, quiz);
        post(admin, "/api/org/quizzes/" + quiz + "/archive", null, 200);
        assertThat(mails("exam-cancelled", waiting.email())).isEqualTo(1);
        assertThat(mails("exam-cancelled", started.email())).isZero();
    }

    @Test
    void removingOneAssignmentEmailsOnlyTheStudentsLeftWithoutTheExam() throws Exception {
        College a = newCollege();
        long d1 = newDept(a), d2 = newDept(a);
        Member s1 = member(a, "STUDENT", d1), s2 = member(a, "STUDENT", d2);
        String admin = a.admin().token();
        long quiz = quiz(admin, List.of(d1, d2), Map.of());
        JsonNode list = get(admin, "/api/org/quizzes/" + quiz + "/assignments", 200);
        long toRemove = 0;
        for (JsonNode n : list.get("items")) if (n.toString().contains(":" + d1 + ",") || n.toString().contains(":" + d1 + "}")) toRemove = n.get("id").asLong();
        assertThat(toRemove).as(list.toString()).isNotZero();
        delete(admin, "/api/org/quizzes/" + quiz + "/assignments/" + toRemove, 204);
        assertThat(mails("exam-cancelled", s1.email())).isEqualTo(1);
        assertThat(mails("exam-cancelled", s2.email())).isZero();
    }

    @Test
    void aReceiptIsSentWhenTheResultIsHeldAndNoEmailAtAllWhenTheResultIsInstant() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member held = member(a, "STUDENT", d), instant = member(a, "STUDENT", d);
        String admin = a.admin().token();
        long holdQuiz = quiz(admin, List.of(d), Map.of("holdResults", true));
        long instantQuiz = quiz(admin, List.of(d), Map.of());

        long attempt = take(held, holdQuiz);
        assertThat(mails("attempt-submitted", held.email())).isEqualTo(1);
        assertThat(str("select dedupe_key from email_outbox where template = 'attempt-submitted' and to_address = ?", held.email())).isEqualTo("receipt:" + attempt);
        assertThat(mails("result-published", held.email())).isZero();

        take(instant, instantQuiz);
        assertThat(mails("attempt-submitted", instant.email())).isZero();
        assertThat(mails("result-published", instant.email())).isZero();
    }

    @Test
    void remindersGoOutAt24HoursAndAt1HourOnceEachAndNeverToThoseWhoStartedOrSwitchedThemOff() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member started = member(a, "STUDENT", d), waiting = member(a, "STUDENT", d), off = member(a, "STUDENT", d);
        put(off.token(), "/api/me/notification-preferences", List.of(Map.of("category", "EXAM_REMINDER", "enabled", false)), 200);
        long quiz = quiz(a.admin().token(), List.of(d), Map.of());
        take(started, quiz);
        // the exam now opens in 23 hours and was published days ago
        jdbc.update("update quizzes set starts_at = now() + interval '23 hours', ends_at = now() + interval '30 hours', published_at = now() - interval '3 days' where quiz_id = ?", quiz);
        Instant now = Instant.now();

        reminders.runOnce(now);
        assertThat(mailsWithKey("reminder:" + quiz + ":")).isEqualTo(2);
        assertThat(mails("exam-reminder", waiting.email())).isEqualTo(1);
        assertThat(mails("exam-reminder", started.email())).isZero();
        assertThat(count("select count(*) from email_outbox where template = 'exam-reminder' and to_address = ? and status = 'SKIPPED_PREFERENCE'", off.email())).isEqualTo(1);
        assertThat(str("select body_text from email_outbox where template = 'exam-reminder' and to_address = ?", waiting.email())).contains("in 1 day");

        reminders.runOnce(now.plusSeconds(60)); // the same reminder is never sent twice
        assertThat(mailsWithKey("reminder:" + quiz + ":")).isEqualTo(2);

        reminders.runOnce(now.plus(Duration.ofHours(22)).plusSeconds(60)); // now it is the 1 hour reminder
        assertThat(mails("exam-reminder", waiting.email())).isEqualTo(2);
        assertThat(mails("exam-reminder", started.email())).isZero();
        assertThat(str("select body_text from email_outbox where template = 'exam-reminder' and to_address = ? order by id desc limit 1", waiting.email())).contains("in 1 hour");
        reminders.runOnce(now.plus(Duration.ofHours(22)).plusSeconds(120));
        assertThat(mails("exam-reminder", waiting.email())).isEqualTo(2);
        assertThat(count("select count(*) from exam_reminder_run where quiz_id = ?", quiz)).isEqualTo(2);
    }

    @Test
    void aQuizPublishedAfterTheReminderTimeGetsNoLateReminderAndTheOffsetsAreAnAdminSetting() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member s = member(a, "STUDENT", d);
        long quiz = quiz(a.admin().token(), List.of(d), Map.of());
        jdbc.update("update quizzes set starts_at = now() + interval '23 hours', ends_at = now() + interval '30 hours' where quiz_id = ?", quiz);
        reminders.runOnce(Instant.now());
        assertThat(mails("exam-reminder", s.email())).as("published 23 hours before: the assignment email already said it").isZero();
        assertThat(mails("quiz-assigned", s.email())).isEqualTo(1);

        assertThat(code(put(adminToken, "/api/admin/notification-settings", Map.of("requireVerifiedEmailToAttempt", false,
                "examReminderOffsets", List.of("PT24H", "nonsense"), "contactFormEnabled", true), 400))).isEqualTo("VALIDATION_FAILED");
        put(adminToken, "/api/admin/notification-settings", Map.of("requireVerifiedEmailToAttempt", false,
                "examReminderOffsets", List.of("PT2H"), "contactFormEnabled", true), 200);
        assertThat(get(adminToken, "/api/admin/notification-settings", 200).get("examReminderOffsets").toString()).isEqualTo("[\"PT2H\"]");
        get(a.admin().token(), "/api/admin/notification-settings", 403);
        put(a.admin().token(), "/api/admin/notification-settings", Map.of("requireVerifiedEmailToAttempt", false, "examReminderOffsets", List.of(), "contactFormEnabled", true), 403);
        get(null, "/api/admin/notification-settings", 401);
    }

    // ------------------------------------------------------------------ 6. attachments

    @Test
    void theResultCardAndTheCertificateAreAttachedAndBuiltOnlyWhenTheMailIsSent() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member s = member(a, "STUDENT", d);
        String admin = a.admin().token();
        long quiz = quiz(admin, List.of(d), Map.of("holdResults", true, "passMarks", 5));
        long attempt = take(s, quiz);
        post(admin, "/api/org/quizzes/" + quiz + "/results/publish", null, 200);

        long resultMail = jdbc.queryForObject("select id from email_outbox where template = 'result-published' and to_address = ?", Long.class, s.email());
        // queued with a reference, not with the bytes
        assertThat(count("select count(*) from email_attachment where outbox_id = ? and kind = 'RESULT_CARD' and ref_id = ?", resultMail, attempt)).isEqualTo(1);
        assertThat(str("select filename from email_attachment where outbox_id = ?", resultMail)).endsWith(".pdf");
        assertThat(str("select body_text from email_outbox where id = ?", resultMail)).contains("https://quiz.example").containsIgnoringCase("attached");

        long cert = post(admin, "/api/org/attempts/" + attempt + "/certificate", null, 200).get("id").asLong();
        long certMail = jdbc.queryForObject("select id from email_outbox where template = 'certificate-issued' and to_address = ?", Long.class, s.email());
        assertThat(count("select count(*) from email_attachment where outbox_id = ? and kind = 'CERTIFICATE' and ref_id = ?", certMail, cert)).isEqualTo(1);

        dispatchUntilSent(resultMail);
        dispatchUntilSent(certMail);
        for (long mail : new long[]{resultMail, certMail}) {
            long box = jdbc.queryForObject("select id from dev_mailbox where outbox_id = ?", Long.class, mail);
            byte[] pdf = jdbc.queryForObject("select content from dev_mailbox_attachment where mailbox_id = ?", byte[].class, box);
            assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
            assertThat(pdf.length).isBetween(500, EmailDispatcher.MAX_ATTACHMENT_BYTES);
            assertThat(str("select content_type from dev_mailbox_attachment where mailbox_id = ?", box)).isEqualTo("application/pdf");
        }
        // the admin view lists the attachment without its bytes
        JsonNode detail = get(adminToken, "/api/admin/emails/" + resultMail, 200);
        assertThat(detail.get("attachments")).hasSize(1);
        assertThat(detail.toString()).doesNotContain("%PDF");
    }

    @Test
    void anAttachmentThatCannotBeBuiltDoesNotStopTheEmail() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member s = member(a, "STUDENT", d);
        String admin = a.admin().token();
        long quiz = quiz(admin, List.of(d), Map.of("holdResults", true));
        take(s, quiz);
        post(admin, "/api/org/quizzes/" + quiz + "/results/publish", null, 200);
        long mail = jdbc.queryForObject("select id from email_outbox where template = 'result-published' and to_address = ?", Long.class, s.email());
        jdbc.update("update email_attachment set ref_id = 987654321 where outbox_id = ?", mail); // an attempt that does not exist
        dispatchUntilSent(mail);
        long box = jdbc.queryForObject("select id from dev_mailbox where outbox_id = ?", Long.class, mail);
        assertThat(count("select count(*) from dev_mailbox_attachment where mailbox_id = ?", box)).isZero();
    }

    // ------------------------------------------------------------------ 7. contact form

    @Test
    void anyoneCanSendAMessageAndTheAdminsAreEmailed() throws Exception {
        Map<String, Object> msg = Map.of("name", "Visitor", "email", "visitor@example.test", "subject", "Hello " + uniq("s"), "message", "I have a question.");
        assertThat(get(null, "/api/public/contact/status", 200).get("enabled").asBoolean()).isTrue();
        int before = count("select count(*) from contact_message");
        int mailsBefore = count("select count(*) from email_outbox where template = 'contact-received'");
        postFrom(ip(), null, "/api/public/contact", msg, 202);
        assertThat(count("select count(*) from contact_message")).isEqualTo(before + 1);
        assertThat(count("select count(*) from email_outbox where template = 'contact-received'")).isGreaterThan(mailsBefore);
        assertThat(str("select status from contact_message order by id desc limit 1")).isEqualTo("NEW");

        assertThat(code(postFrom(ip(), null, "/api/public/contact", Map.of("name", "V", "email", "not-an-email", "subject", "s", "message", "m"), 400))).isEqualTo("VALIDATION_FAILED");
        postFrom(ip(), null, "/api/public/contact", Map.of("name", "V", "email", "v@example.test", "subject", "s", "message", "m".repeat(5001)), 400);
        postFrom(ip(), null, "/api/public/contact", Map.of("name", "V", "email", "v@example.test", "subject", "", "message", "m"), 400);
    }

    @Test
    void aFilledHoneypotLooksLikeSuccessAndStoresNothing() throws Exception {
        int before = count("select count(*) from contact_message");
        Map<String, Object> bot = Map.of("name", "Bot", "email", "bot@example.test", "subject", "Buy now", "message", "spam", "website", "http://spam.example");
        assertThat(postFrom(ip(), null, "/api/public/contact", bot, 202).get("status").asText()).isEqualTo("RECEIVED");
        assertThat(count("select count(*) from contact_message")).isEqualTo(before);
    }

    @Test
    void theContactFormIsLimitedPerAddressAndCanBeSwitchedOff() throws Exception {
        String ip = ip();
        Map<String, Object> msg = Map.of("name", "Visitor", "email", "visitor@example.test", "subject", "Limit", "message", "text");
        for (int i = 0; i < 5; i++) postFrom(ip, null, "/api/public/contact", msg, 202);
        assertThat(code(postFrom(ip, null, "/api/public/contact", msg, 429))).isEqualTo("RATE_LIMITED");

        put(adminToken, "/api/admin/notification-settings", Map.of("requireVerifiedEmailToAttempt", false,
                "examReminderOffsets", List.of("PT24H", "PT1H"), "contactFormEnabled", false), 200);
        assertThat(get(null, "/api/public/contact/status", 200).get("enabled").asBoolean()).isFalse();
        assertThat(code(postFrom(ip(), null, "/api/public/contact", msg, 404))).isEqualTo("CONTACT_DISABLED");
    }

    @Test
    void onlyThePlatformAdminReadsMessagesPagesThroughThemAndMovesTheirStatus() throws Exception {
        College a = newCollege();
        for (int i = 0; i < 3; i++) {
            postFrom(ip(), null, "/api/public/contact", Map.of("name", "V" + i, "email", "v@example.test", "subject", "Page " + i, "message", "text " + i), 202);
        }
        get(a.admin().token(), "/api/admin/contact-messages", 403);
        get(null, "/api/admin/contact-messages", 401);
        patch(a.admin().token(), "/api/admin/contact-messages/1", Map.of("status", "READ"), 403);

        JsonNode first = get(adminToken, "/api/admin/contact-messages?limit=2", 200);
        assertThat(first.get("items")).hasSize(2);
        long next = first.get("nextCursor").asLong();
        JsonNode second = get(adminToken, "/api/admin/contact-messages?limit=2&cursor=" + next, 200);
        assertThat(second.get("items").size()).isGreaterThanOrEqualTo(1);
        long firstId = first.at("/items/0/id").asLong();
        assertThat(firstId).isGreaterThan(first.at("/items/1/id").asLong()); // newest first
        assertThat(second.at("/items/0/id").asLong()).isLessThan(first.at("/items/1/id").asLong());

        String url = "/api/admin/contact-messages/" + firstId;
        assertThat(patch(adminToken, url, Map.of("status", "READ"), 200).get("status").asText()).isEqualTo("READ");
        patch(adminToken, url, Map.of("status", "ARCHIVED"), 200);
        patch(adminToken, url, Map.of("status", "NEW"), 409);
        patch(adminToken, url, Map.of("status", "READ"), 200);
        patch(adminToken, "/api/admin/contact-messages/987654321", Map.of("status", "READ"), 404);
        assertThat(count("select count(*) from audit_log where action = 'CONTACT_MESSAGE_UPDATED'")).isGreaterThanOrEqualTo(3);
    }
}
