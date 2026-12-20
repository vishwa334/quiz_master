package com.project.quizmasterbackend.it;

import com.project.quizmasterbackend.apisec.ApiSecurityFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * PROOF OF INERTNESS (Phase 16.6 to 16.8, backend), with the switch off (the default): the seal-and-lock filter does not exist, requests that carry every
 * envelope header and an Idempotency-Key are answered exactly like requests without them (bodies, headers, multipart, file downloads, exports, SEO pages,
 * the payment webhook), nothing is buffered or decrypted, and no nonce, idempotency, device or audit row is written.
 */
class ApiSealingFlagOffIntegrationTest extends LearningTestBase {

    @Autowired ApplicationContext context;
    @Autowired FilterChainProxy filterChain;

    private static final String[][] JUNK = {
            {"QM-Sec-Version", "qm-sec/1"}, {"QM-Sec-Alg", "A256GCM|RSA-OAEP-256|PS256"}, {"QM-Sec-Kid", "srv-enc-2026-12-01"},
            {"QM-Sec-Ckid", "dev-sig-AAAAAAAAAAAAAAAAAAAAAA"}, {"QM-Sec-Cekid", "dev-enc-AAAAAAAAAAAAAAAAAAAAAA"}, {"QM-Sec-Ts", "1797760800123"},
            {"QM-Sec-Nonce", "AAAAAAAAAAAAAAAAAAAAAA"}, {"QM-Sec-Rid", "3f1c2a4e-8b7d-4c3e-9a2b-1d2e3f405162"}, {"QM-Sec-Content-Type", "application/json"},
            {"QM-Sec-Ek", "AAAA"}, {"QM-Sec-Iv", "AAAA"}, {"QM-Sec-Sig", "AAAA"}, {"QM-Sec-Ticket", "AAAA"}};

    private long rows() {
        return count("select (select count(*) from api_nonces) + (select count(*) from api_idempotency) + (select count(*) from client_devices) "
                + "+ (select count(*) from client_public_keys) + (select count(*) from security_challenges) + (select count(*) from security_audit_log "
                + "where event not like 'QMSEC_REPORT_ONLY%')");
    }

    private MockHttpServletRequestBuilder withJunk(MockHttpServletRequestBuilder b) {
        for (String[] h : JUNK) b.header(h[0], h[1]);
        return b.header("Idempotency-Key", UUID.randomUUID().toString());
    }

    private record Seen(int status, String contentType, byte[] body, TreeSet<String> headerNames) {
    }

    private Seen seen(MockHttpServletResponse r) {
        TreeSet<String> names = new TreeSet<>();
        r.getHeaderNames().forEach(n -> names.add(n.toLowerCase()));
        names.remove("date");
        return new Seen(r.getStatus(), r.getContentType(), r.getContentAsByteArray(), names);
    }

    /** Sends the same request plain and with every security header; both must be answered alike. */
    private void assertUnchanged(String what, Function<Void, MockHttpServletRequestBuilder> make, boolean sameBody) throws Exception {
        long before = rows();
        Seen plain = seen(mvc.perform(make.apply(null)).andReturn().getResponse());
        Seen junk = seen(mvc.perform(withJunk(make.apply(null))).andReturn().getResponse());
        assertThat(junk.status()).as(what + " status").isEqualTo(plain.status());
        assertThat(junk.contentType()).as(what + " content type").isEqualTo(plain.contentType());
        assertThat(junk.headerNames()).as(what + " header names").isEqualTo(plain.headerNames());
        if (sameBody) assertThat(junk.body()).as(what + " body").isEqualTo(plain.body());
        assertThat(junk.headerNames()).noneMatch(n -> n.startsWith("qm-sec-") || n.equals("idempotent-replayed") || n.equals("upgrade"));
        assertThat(rows()).as(what + ": no nonce, idempotency, device or audit row is written").isEqualTo(before);
    }

    @Test
    void theFilterDoesNotExistAndIsNotInTheSecurityChain() {
        assertThat(context.getBeanNamesForType(ApiSecurityFilter.class)).isEmpty();
        List<Class<?>> classes = new ArrayList<>();
        filterChain.getFilterChains().forEach(c -> c.getFilters().forEach(f -> classes.add(f.getClass())));
        assertThat(classes).isNotEmpty().doesNotContain(ApiSecurityFilter.class);
    }

    @Test
    void jsonRequestsAndAnswersAreUnchanged() throws Exception {
        Person u = registerUser();
        assertUnchanged("GET /api/me", x -> request(HttpMethod.GET, "/api/me").header("Authorization", "Bearer " + u.token()), true);
        assertUnchanged("POST wrong password", x -> request(HttpMethod.POST, "/api/me/password").header("Authorization", "Bearer " + u.token())
                .contentType("application/json").content("{\"currentPassword\":\"nope\",\"newPassword\":\"Another!2026x\"}"), true);
        assertUnchanged("401 without a token", x -> request(HttpMethod.GET, "/api/me"), true);
        assertUnchanged("403 role check", x -> request(HttpMethod.GET, "/api/admin/emails").header("Authorization", "Bearer " + u.token()), true);
        assertUnchanged("malformed JSON", x -> request(HttpMethod.POST, "/api/me/email").header("Authorization", "Bearer " + u.token())
                .contentType("application/json").content("{not json"), true);
    }

    @Test
    void multipartUploadsAreUnchanged() throws Exception {
        Person u = registerUser();
        byte[] png = smallPng();
        long before = rows();
        Function<Void, MockHttpServletRequestBuilder> make = x -> multipart(HttpMethod.PUT, "/api/me/photo").file(new MockMultipartFile("file", "me.png", "image/png", png))
                .header("Authorization", "Bearer " + u.token());
        MockHttpServletResponse plain = mvc.perform(make.apply(null)).andReturn().getResponse();
        MockHttpServletResponse junk = mvc.perform(withJunk(make.apply(null))).andReturn().getResponse();
        assertThat(plain.getStatus()).isEqualTo(200);
        assertThat(junk.getStatus()).isEqualTo(200);
        assertThat(junk.getHeaderNames()).noneMatch(n -> n.toLowerCase().startsWith("qm-sec-"));
        assertThat(rows()).isEqualTo(before);
        // a bad upload keeps its message
        MockHttpServletResponse bad = mvc.perform(withJunk(multipart(HttpMethod.PUT, "/api/me/photo").file(new MockMultipartFile("file", "x.txt", "text/plain", "hi".getBytes()))
                .header("Authorization", "Bearer " + u.token()))).andReturn().getResponse();
        MockHttpServletResponse badPlain = mvc.perform(multipart(HttpMethod.PUT, "/api/me/photo").file(new MockMultipartFile("file", "x.txt", "text/plain", "hi".getBytes()))
                .header("Authorization", "Bearer " + u.token())).andReturn().getResponse();
        assertThat(bad.getStatus()).isEqualTo(badPlain.getStatus());
        assertThat(json.readTree(bad.getContentAsString())).isEqualTo(json.readTree(badPlain.getContentAsString()));
    }

    @Test
    void fileDownloadsExportsAndStreamsAreUnchanged() throws Exception {
        College college = newCollege();
        String token = college.admin().token();
        assertUnchanged("CSV template download", x -> request(HttpMethod.GET, "/api/org/imports/template").header("Authorization", "Bearer " + token), true);
        MockHttpServletResponse csv = mvc.perform(withJunk(request(HttpMethod.GET, "/api/org/imports/template").header("Authorization", "Bearer " + token))).andReturn().getResponse();
        assertThat(csv.getStatus()).isEqualTo(200);
        assertThat(csv.getContentAsString(StandardCharsets.UTF_8)).isNotBlank();
        assertThat(csv.getHeader("Content-Disposition")).isNotBlank();
        assertUnchanged("export list", x -> request(HttpMethod.GET, "/api/exports").header("Authorization", "Bearer " + token), false);
    }

    @Test
    void seoPagesPublicRoutesAndTheWebhookAreUnchanged() throws Exception {
        assertUnchanged("sitemap", x -> request(HttpMethod.GET, "/sitemap.xml"), true);
        assertUnchanged("robots", x -> request(HttpMethod.GET, "/robots.txt"), true);
        assertUnchanged("explore page", x -> request(HttpMethod.GET, "/explore"), true);
        assertUnchanged("public quiz list", x -> request(HttpMethod.GET, "/api/public/quizzes"), false);
        assertUnchanged("payment webhook", x -> request(HttpMethod.POST, "/api/payments/stripe/webhook").contentType("application/json").content("{\"x\":1}"), true);
        assertUnchanged("login", x -> request(HttpMethod.POST, "/api/login").contentType("application/json").content("{\"username\":\"nobody\",\"password\":\"x\"}"), true);
    }

    @Test
    void anIdempotencyKeyOnAnIdempotentRouteIsIgnoredAndStoresNothing() throws Exception {
        College college = newCollege();
        String token = college.admin().token();
        long before = rows();
        String key = UUID.randomUUID().toString();
        List<Integer> statuses = new ArrayList<>();
        List<String> bodies = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            MockHttpServletResponse r = mvc.perform(request(HttpMethod.POST, "/api/org/members/bulk").header("Authorization", "Bearer " + token).header("Idempotency-Key", key)
                    .contentType("application/json").content("{\"members\":[]}")).andReturn().getResponse();
            statuses.add(r.getStatus());
            bodies.add(r.getContentAsString());
            assertThat(r.getHeader("Idempotent-Replayed")).isNull();
        }
        assertThat(statuses.get(1)).isEqualTo(statuses.get(0));
        assertThat(json.readTree(bodies.get(1))).isEqualTo(json.readTree(bodies.get(0)));          // same content (field order of a map is not fixed)
        assertThat(rows()).isEqualTo(before);
        assertThat(count("select count(*) from api_idempotency where idem_key = ?::uuid", key)).isZero();   // (other test classes leave rows of their own in the shared table)
    }

    @Test
    void theKeySetStillSaysDisabled() throws Exception {
        MockHttpServletResponse r = mvc.perform(request(HttpMethod.GET, "/api/security/keys")).andReturn().getResponse();
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(json.readTree(r.getContentAsString()).get("enabled").asBoolean()).isFalse();
        assertThat(r.getHeader("QM-Sec-Sig")).isNull();
    }
}
