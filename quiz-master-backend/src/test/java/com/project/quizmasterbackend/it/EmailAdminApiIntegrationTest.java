package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.email.EmailDispatcher;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Email admin APIs with real JWTs: log, detail, retry/cancel state machine, test email, config, dev mailbox, college view. */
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
class EmailAdminApiIntegrationTest {

    static final String PW = "Passw0rd!2026";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired EmailDispatcher dispatcher;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    final AtomicInteger seq = new AtomicInteger();
    String adminToken;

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
        adminToken = token(name);
    }

    String uniq(String p) {
        return p + run + seq.incrementAndGet();
    }

    JsonNode send(HttpMethod method, String token, String url, Object body, int expected) throws Exception {
        MockHttpServletRequestBuilder b = request(method, url);
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        var res = mvc.perform(b).andReturn().getResponse();
        String text = res.getContentAsString();
        assertThat(res.getStatus()).as("%s %s -> %s", method, url, text).isEqualTo(expected);
        return text.isBlank() ? json.createObjectNode() : json.readTree(text);
    }

    JsonNode get(String tok, String url, int status) throws Exception { return send(HttpMethod.GET, tok, url, null, status); }
    JsonNode post(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.POST, tok, url, body, status); }

    String token(String identifier) throws Exception {
        return post(null, "/api/login", Map.of("username", identifier, "password", PW), 200).get("jwtToken").asText();
    }

    String code(JsonNode body) {
        return body.path("error").path("code").asText();
    }

    record College(long id, String adminToken) {}

    College newCollege() throws Exception {
        String user = uniq("cadm");
        JsonNode created = post(adminToken, "/api/admin/organisations", Map.of("name", "Mail College " + uniq("n"), "contactEmail", "c@example.test",
                "contactPhone", "0123456789", "address", "Main road",
                "collegeAdmin", Map.of("firstName", "Cora", "lastName", "Admin", "email", user + "@example.test", "username", user)), 200);
        String temp = created.get("temporaryPassword").asText();
        String t = post(null, "/api/login", Map.of("username", user, "password", temp), 200).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return new College(created.at("/organisation/id").asLong(), token(user));
    }

    void parkDueRows() {
        jdbc.update("update email_outbox set status = 'CANCELLED' where status in ('QUEUED','RETRYING','SENDING')");
    }

    @Test
    void testEmailFlowRetryCancelAndStateMachine() throws Exception {
        parkDueRows();
        String to = uniq("rcpt") + "@example.test";
        JsonNode queued = post(adminToken, "/api/admin/emails/test", Map.of("to", to), 200);
        long id = queued.get("id").asLong();
        assertThat(queued.get("status").asText()).isEqualTo("QUEUED");
        assertThat(queued.get("toAddress").asText()).isEqualTo(to);
        assertThat(queued.toString()).doesNotContain("bodyHtml").doesNotContain("bodyText");

        // validation
        assertThat(code(post(adminToken, "/api/admin/emails/test", Map.of("to", "nope"), 400))).isEqualTo("VALIDATION_FAILED");

        // QUEUED cannot be retried (only FAILED can)
        assertThat(code(post(adminToken, "/api/admin/emails/" + id + "/retry", null, 409))).isEqualTo("CONFLICT");

        // dispatcher sends it through the DEV mailbox
        dispatcher.runOnce();
        JsonNode detail = get(adminToken, "/api/admin/emails/" + id, 200);
        assertThat(detail.at("/email/status").asText()).isEqualTo("SENT");
        assertThat(detail.at("/email/providerUsed").asText()).isEqualTo("DEV");
        assertThat(detail.get("attempts")).hasSize(1);
        assertThat(detail.at("/attempts/0/outcome").asText()).isEqualTo("SUCCESS");

        // SENT is final
        assertThat(code(post(adminToken, "/api/admin/emails/" + id + "/cancel", null, 409))).isEqualTo("CONFLICT");
        assertThat(code(post(adminToken, "/api/admin/emails/" + id + "/retry", null, 409))).isEqualTo("CONFLICT");

        // filters
        JsonNode byStatus = get(adminToken, "/api/admin/emails?status=SENT&q=" + to + "&limit=5", 200);
        assertThat(byStatus.get("items")).hasSize(1);
        assertThat(get(adminToken, "/api/admin/emails?provider=DEV&q=" + to, 200).get("items")).hasSize(1);
        assertThat(get(adminToken, "/api/admin/emails?status=FAILED&q=" + to, 200).get("items")).isEmpty();
        get(adminToken, "/api/admin/emails?status=BOGUS", 400);
        get(adminToken, "/api/admin/emails?limit=0", 400);
        get(adminToken, "/api/admin/emails/987654321", 404);

        // dev mailbox viewer
        JsonNode box = get(adminToken, "/api/admin/dev-mailbox?limit=50", 200);
        long boxId = -1;
        for (JsonNode m : box.get("items")) if (m.get("outboxId").asLong() == id) boxId = m.get("id").asLong();
        assertThat(boxId).isPositive();
        JsonNode msg = get(adminToken, "/api/admin/dev-mailbox/" + boxId, 200);
        assertThat(msg.get("bodyHtml").asText()).contains("<html").contains("Test email");
        assertThat(msg.get("bodyText").asText()).contains("test email");
        get(adminToken, "/api/admin/dev-mailbox/987654321", 404);

        // FAILED -> retry (attempts reset) -> QUEUED; QUEUED -> cancel -> CANCELLED -> final
        long failed = post(adminToken, "/api/admin/emails/test", Map.of("to", uniq("rcpt") + "@example.test"), 200).get("id").asLong();
        jdbc.update("update email_outbox set status='FAILED', attempts=5, last_error='boom' where id = ?", failed);
        JsonNode retried = post(adminToken, "/api/admin/emails/" + failed + "/retry", null, 200);
        assertThat(retried.get("status").asText()).isEqualTo("QUEUED");
        assertThat(retried.get("attempts").asInt()).isZero();
        assertThat(retried.get("lastError").isNull()).isTrue();
        JsonNode cancelled = post(adminToken, "/api/admin/emails/" + failed + "/cancel", null, 200);
        assertThat(cancelled.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(code(post(adminToken, "/api/admin/emails/" + failed + "/cancel", null, 409))).isEqualTo("CONFLICT");
        assertThat(code(post(adminToken, "/api/admin/emails/" + failed + "/retry", null, 409))).isEqualTo("CONFLICT");

        // SENDING cannot be cancelled
        long sending = post(adminToken, "/api/admin/emails/test", Map.of("to", uniq("rcpt") + "@example.test"), 200).get("id").asLong();
        jdbc.update("update email_outbox set status='SENDING', attempts=1, claimed_at=now() where id = ?", sending);
        post(adminToken, "/api/admin/emails/" + sending + "/cancel", null, 409);
        jdbc.update("update email_outbox set status='CANCELLED' where id = ?", sending);

        // audit rows
        JsonNode audit = get(adminToken, "/api/admin/audit-log?action=EMAIL_TEST_QUEUED&limit=5", 200);
        assertThat(audit.get("items")).isNotEmpty();
        assertThat(get(adminToken, "/api/admin/audit-log?action=EMAIL_RETRIED&limit=5", 200).get("items")).isNotEmpty();
        assertThat(get(adminToken, "/api/admin/audit-log?action=EMAIL_CANCELLED&limit=5", 200).get("items")).isNotEmpty();
        assertThat(audit.toString()).doesNotContain(to);
    }

    @Test
    void configShowsProvidersAndCountsButNoSecrets() throws Exception {
        JsonNode cfg = get(adminToken, "/api/admin/emails/config", 200);
        assertThat(cfg.get("activeProvider").asText()).isEqualTo("DEV");
        assertThat(cfg.get("backupProvider").isNull()).isTrue();
        assertThat(cfg.get("fromAddress").asText()).isNotBlank();
        assertThat(cfg.get("maxAttempts").asInt()).isEqualTo(5);
        assertThat(cfg.at("/providers/0/name").asText()).isEqualTo("DEV");
        assertThat(cfg.at("/providers/0/sentToday").asLong()).isGreaterThanOrEqualTo(0);
        String text = cfg.toString().toLowerCase();
        assertThat(text).doesNotContain("password").doesNotContain("apikey").doesNotContain("api_key").doesNotContain("secret").doesNotContain("token");
    }

    @Test
    void accessRulesAndCollegeView() throws Exception {
        parkDueRows();
        College a = newCollege();
        College b = newCollege();
        // two emails for college A, one for college B, one with no college
        for (long[] spec : new long[][]{{a.id()}, {a.id()}, {b.id()}}) {
            jdbc.update("insert into email_outbox (organisation_id, template, to_address, subject, body_text, body_html, status) "
                    + "values (?, 'member-invite', ?, 'Hello', 't', 'h', 'SENT')", spec[0], uniq("org") + "@example.test");
        }
        JsonNode pageA = get(a.adminToken(), "/api/org/emails?limit=50", 200);
        assertThat(pageA.get("items")).hasSize(2);
        for (JsonNode e : pageA.get("items")) {
            assertThat(e.has("lastError")).isFalse();
            assertThat(e.has("providerUsed")).isFalse();
            assertThat(e.has("bodyHtml")).isFalse();
            assertThat(e.get("status").asText()).isEqualTo("SENT");
        }
        // cursor paging
        JsonNode first = get(a.adminToken(), "/api/org/emails?limit=1", 200);
        assertThat(first.get("items")).hasSize(1);
        assertThat(first.get("nextCursor").isNull()).isFalse();
        JsonNode second = get(a.adminToken(), "/api/org/emails?limit=1&cursor=" + first.get("nextCursor").asLong(), 200);
        assertThat(second.get("items")).hasSize(1);
        assertThat(second.at("/items/0/id").asLong()).isNotEqualTo(first.at("/items/0/id").asLong());
        assertThat(get(b.adminToken(), "/api/org/emails", 200).get("items")).hasSize(1);

        // platform admin has no ORG_* authority; college admin has no ADMIN authority; anonymous is rejected
        get(adminToken, "/api/org/emails", 403);
        get(a.adminToken(), "/api/admin/emails", 403);
        get(a.adminToken(), "/api/admin/emails/config", 403);
        get(a.adminToken(), "/api/admin/dev-mailbox", 403);
        post(a.adminToken(), "/api/admin/emails/test", Map.of("to", "x@example.test"), 403);
        post(a.adminToken(), "/api/admin/emails/1/retry", null, 403);
        post(a.adminToken(), "/api/admin/emails/1/cancel", null, 403);
        get(null, "/api/admin/emails", 401);
        get(null, "/api/org/emails", 401);
    }
}
