package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.apisec.ReportOnlyWatch;
import com.project.quizmasterbackend.apisec.ServerKeyProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 16.2/16.3 with the server switch off (the default): the application starts without keys, nothing about request handling changes,
 * and the discovery endpoints answer "enabled:false".
 */
class ApiSecurityFlagOffIntegrationTest extends LearningTestBase {
    static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder rq(String url) { return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url); }
    static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder rqPost(String url) { return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url); }
    static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder rqOptions(String url) { return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options(url); }


    @Autowired ServerKeyProvider keys;
    @Autowired ReportOnlyWatch watch;
    @org.springframework.beans.factory.annotation.Value("${app.cors.allowed-origins}") String allowedOrigins;

    @Test
    void theApplicationRunsWithoutKeysAndTheWatchHasNothingToSay() {
        assertThat(keys.available()).isFalse();
        assertThat(keys.publicKeys()).isEmpty();
        assertThat(watch.check(LocalDate.of(2099, 1, 1))).isEqualTo(ReportOnlyWatch.State.NOT_APPLICABLE);
        assertThat(count("select count(*) from security_audit_log where event like 'QMSEC_REPORT_ONLY%'")).isZero();
    }

    @Test
    void theKeySetSaysDisabledAndIsNotSignedAndCarriesNoKeys() throws Exception {
        MockHttpServletResponse res = mvc.perform(rq("/api/security/keys")).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentType()).startsWith("application/json");
        assertThat(res.getHeader("Cache-Control")).contains("no-store");
        assertThat(res.getHeaderNames()).noneMatch(n -> n.toLowerCase().startsWith("qm-sec-"));
        JsonNode body = json.readTree(res.getContentAsString(StandardCharsets.UTF_8));
        assertThat(body.get("enabled").asBoolean()).isFalse();
        assertThat(body.get("protocols")).hasSize(1);
        assertThat(body.get("protocols").get(0).asText()).isEqualTo("qm-sec/1");
        assertThat(body.get("keys")).isEmpty();
        assertThat(body.get("policy")).isEmpty();
        assertThat(body.get("serverTime").asLong()).isBetween(System.currentTimeMillis() - 60_000, System.currentTimeMillis() + 60_000);
    }

    @Test
    void theTimeEndpointIsPublic() throws Exception {
        JsonNode t = json.readTree(mvc.perform(rq("/api/security/time")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(t.get("serverTime").asLong()).isBetween(System.currentTimeMillis() - 60_000, System.currentTimeMillis() + 60_000);
    }

    @Test
    void onlyGetIsPublic() throws Exception {
        assertThat(mvc.perform(rqPost("/api/security/keys")).andReturn().getResponse().getStatus()).isEqualTo(401);       // only GET is permitted without a token
        assertThat(mvc.perform(rqPost("/api/security/time")).andReturn().getResponse().getStatus()).isEqualTo(401);       // only GET is permitted without a token
    }

    @Test
    void requestsCarryingEnvelopeHeadersAreHandledExactlyAsBefore() throws Exception {
        Person user = registerUser();
        JsonNode plain = get(user.token(), "/api/me", 200);
        MockHttpServletRequestBuilder withHeaders = rq("/api/me").header("Authorization", "Bearer " + user.token()).header("QM-Sec-Version", "qm-sec/1")
                .header("QM-Sec-Alg", "A256GCM|RSA-OAEP-256|PS256").header("QM-Sec-Sig", "AAAA").header("QM-Sec-Kid", "srv-enc-2026-12-01")
                .header("Idempotency-Key", "not-a-uuid");
        MockHttpServletResponse res = mvc.perform(withHeaders).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(json.readTree(res.getContentAsString(StandardCharsets.UTF_8))).isEqualTo(plain);
        assertThat(res.getHeaderNames()).noneMatch(n -> n.toLowerCase().startsWith("qm-sec-")).doesNotContain("Idempotent-Replayed");
        // an unauthenticated call is still refused the same way
        assertThat(mvc.perform(rq("/api/me").header("QM-Sec-Version", "qm-sec/1")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void theBrowserMayReadAndSendTheEnvelopeHeadersAcrossOrigins() throws Exception {
        String origin = allowedOrigins.split(",")[0].trim();
        MockHttpServletResponse res = mvc.perform(rqOptions("/api/security/keys").header("Origin", origin).header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "qm-sec-version,qm-sec-sig,qm-sec-rid,idempotency-key,authorization,content-type")).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getHeader("Access-Control-Allow-Origin")).isEqualTo(origin);
        String allowed = res.getHeader("Access-Control-Allow-Headers").toLowerCase();
        for (String h : List.of("qm-sec-version", "qm-sec-sig", "qm-sec-rid", "idempotency-key", "authorization", "content-type")) assertThat(allowed).contains(h);
        assertThat(res.getHeader("Access-Control-Max-Age")).isEqualTo("600");

        MockHttpServletResponse actual = mvc.perform(rq("/api/security/keys").header("Origin", origin)).andReturn().getResponse();
        String exposed = String.valueOf(actual.getHeader("Access-Control-Expose-Headers")).toLowerCase();
        for (String h : List.of("qm-sec-sig", "qm-sec-resp-id", "qm-sec-rotate", "idempotent-replayed", "retry-after")) assertThat(exposed).contains(h);
        // the old exposed header stays
        assertThat(exposed).contains("x-auth-token");
    }

    @Test
    void theSettingsScreenStillSavesTheOlderSettings() throws Exception {
        JsonNode before = get(adminToken, "/api/admin/platform-settings", 200);
        assertThat(before.get("securityApiEnabled").asBoolean()).isFalse();
        JsonNode saved = put(adminToken, "/api/admin/platform-settings", Map.of("homeLearningRowsVisible", before.get("homeLearningRowsVisible").asBoolean()), 200);
        assertThat(saved).isEqualTo(before);
    }
}
