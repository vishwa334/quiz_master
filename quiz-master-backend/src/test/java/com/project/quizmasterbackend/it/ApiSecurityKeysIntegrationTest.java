package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.apisec.Base64Url;
import com.project.quizmasterbackend.apisec.CanonicalString;
import com.project.quizmasterbackend.apisec.QmSecCrypto;
import com.project.quizmasterbackend.apisec.ReportOnlyWatch;
import com.project.quizmasterbackend.apisec.RsaKeys;
import com.project.quizmasterbackend.apisec.SecuritySettings;
import com.project.quizmasterbackend.apisec.ServerKeyProvider;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 16.2/16.3 with the server switch ON and the published TEST ONLY keys in a temporary key folder (allowed only through
 * security.api.allow-test-keys): the key set endpoint, its signature, and the daily report-only watch (fail open plus alert).
 */
class ApiSecurityKeysIntegrationTest extends LearningTestBase {

    static Path keyDir;
    static final LocalDate UNTIL = LocalDate.now().plusDays(10);

    static void copy(String resource, String target) throws IOException {
        try (InputStream in = ApiSecurityKeysIntegrationTest.class.getResourceAsStream("/qmsec/test-only-keys/" + resource)) {
            Files.write(keyDir.resolve(target), in.readAllBytes());
        }
    }

    @DynamicPropertySource
    static void securityProps(DynamicPropertyRegistry registry) throws IOException {
        if (keyDir == null) {
            keyDir = Files.createTempDirectory("qm-sec-keys");
            copy("TEST-ONLY-server-enc.private.pem", "srv-enc-2026-12-01.pem");
            copy("TEST-ONLY-server-sign.private.pem", "srv-sign-2026-12-01.pem");
        }
        registry.add("security.api.enabled", () -> "true");
        registry.add("security.api.key-dir", () -> keyDir.toString());
        registry.add("security.api.allow-test-keys", () -> "true");
        registry.add("security.api.report-only-until", UNTIL::toString);
    }
    static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder rq(String url) { return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url); }
    static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder rqPost(String url) { return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url); }
    static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder rqOptions(String url) { return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options(url); }


    @Autowired ServerKeyProvider keys;
    @Autowired ReportOnlyWatch watch;
    @Autowired SecuritySettings settings;

    @BeforeAll
    @AfterAll
    void cleanAudit() {
        jdbc.update("delete from security_audit_log where event like 'QMSEC_REPORT_ONLY%'");
        jdbc.update("delete from platform_setting where setting_key like 'security.%'");
    }

    @Test
    void theKeySetListsOnlyPublicKeysAndModesAndIsSignedByTheServerSigningKey() throws Exception {
        String rid = java.util.UUID.randomUUID().toString();
        MockHttpServletResponse res = mvc.perform(rq("/api/security/keys").header("QM-Sec-Rid", rid)).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        byte[] raw = res.getContentAsByteArray();
        String text = new String(raw, StandardCharsets.UTF_8);
        JsonNode body = json.readTree(raw);

        assertThat(body.get("enabled").asBoolean()).isTrue();
        assertThat(body.get("protocols").get(0).asText()).isEqualTo("qm-sec/1");
        assertThat(body.at("/modes/group1").asText()).isEqualTo("enforce");
        assertThat(body.at("/modes/group2").asText()).isEqualTo("report-only");
        assertThat(body.get("reportOnlyUntil").asText()).isEqualTo(UNTIL.toString());
        assertThat(body.get("autosaveSignOnly").asBoolean()).isFalse();
        assertThat(body.get("keys")).hasSize(2);
        JsonNode enc = body.get("keys").get(0), sig = body.get("keys").get(1);
        assertThat(enc.get("kid").asText()).isEqualTo("srv-enc-2026-12-01");
        assertThat(enc.get("use").asText()).isEqualTo("enc");
        assertThat(enc.get("alg").asText()).isEqualTo("RSA-OAEP-256");
        assertThat(enc.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(sig.get("kid").asText()).isEqualTo("srv-sign-2026-12-01");
        assertThat(sig.get("use").asText()).isEqualTo("sig");
        assertThat(sig.get("alg").asText()).isEqualTo("PS256");
        assertThat(RsaKeys.spkiSha256(Base64Url.decode(enc.get("spki").asText()))).isEqualTo("X5iCTr_a9PwdqeocM3_xjTHnsVAjvfmI1K8GDxGUcEM");
        assertThat(RsaKeys.spkiSha256(Base64Url.decode(sig.get("spki").asText()))).isEqualTo("RtQszPYARQqdSezEqsZDaqoAZpBz_IelDITVPQPg6FE");
        assertThat(text).doesNotContain("PRIVATE").doesNotContain("\"d\"").doesNotContain("pkcs8");
        assertThat(res.getHeader("Cache-Control")).contains("no-store");

        // the signature: what a browser rebuilds from its own request and the response headers
        assertThat(res.getHeader("QM-Sec-Version")).isEqualTo("qm-sec/1");
        assertThat(res.getHeader("QM-Sec-Alg")).isEqualTo("-|-|PS256");
        assertThat(res.getHeader("QM-Sec-Kid")).isEqualTo("srv-sign-2026-12-01");
        assertThat(res.getHeader("QM-Sec-Ckid")).isEqualTo("-");
        assertThat(res.getHeader("QM-Sec-Cekid")).isEqualTo("-");
        assertThat(res.getHeader("QM-Sec-Rid")).as("the request id is echoed").isEqualTo(rid);
        assertThat(res.getHeader("QM-Sec-Ek")).isNull();
        assertThat(res.getHeader("QM-Sec-Iv")).isNull();
        assertThat(res.getHeader("QM-Sec-Content-Type")).isEqualTo("application/json");
        CanonicalString canonical = CanonicalString.response("-|-|PS256", res.getHeader("QM-Sec-Kid"), null, null, "GET", "/api/security/keys", "-", res.getHeader("QM-Sec-Ts"),
                res.getHeader("QM-Sec-Resp-Id"), rid, 200, "application/json", null, null, QmSecCrypto.sha256B64(raw));
        RSAPublicKey serverSign = RsaKeys.parsePublicSpki(Base64Url.decode(sig.get("spki").asText()));
        assertThat(QmSecCrypto.pssVerify(serverSign, canonical.bytes(), Base64Url.decode(res.getHeader("QM-Sec-Sig")))).isTrue();
        assertThat(Math.abs(Long.parseLong(res.getHeader("QM-Sec-Ts")) - System.currentTimeMillis())).isLessThan(60_000);
    }

    @Test
    void theSignatureCoversThePathAndTheQueryOfTheRequest() throws Exception {
        MockHttpServletResponse res = mvc.perform(rq("/api/security/keys").queryParam("b", "2").queryParam("a", "x y")).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getHeader("QM-Sec-Rid")).as("no request id sent: the answer carries a dash").isEqualTo("-");
        byte[] raw = res.getContentAsByteArray();
        JsonNode body = json.readTree(raw);
        RSAPublicKey serverSign = RsaKeys.parsePublicSpki(Base64Url.decode(body.get("keys").get(1).get("spki").asText()));
        CanonicalString right = CanonicalString.response("-|-|PS256", res.getHeader("QM-Sec-Kid"), null, null, "GET", "/api/security/keys", "a=x%20y&b=2", res.getHeader("QM-Sec-Ts"),
                res.getHeader("QM-Sec-Resp-Id"), null, 200, "application/json", null, null, QmSecCrypto.sha256B64(raw));
        CanonicalString wrongQuery = CanonicalString.response("-|-|PS256", res.getHeader("QM-Sec-Kid"), null, null, "GET", "/api/security/keys", "-", res.getHeader("QM-Sec-Ts"),
                res.getHeader("QM-Sec-Resp-Id"), null, 200, "application/json", null, null, QmSecCrypto.sha256B64(raw));
        byte[] sig = Base64Url.decode(res.getHeader("QM-Sec-Sig"));
        assertThat(QmSecCrypto.pssVerify(serverSign, right.bytes(), sig)).isTrue();
        assertThat(QmSecCrypto.pssVerify(serverSign, wrongQuery.bytes(), sig)).isFalse();
        // an invalid request id is not echoed
        assertThat(mvc.perform(rq("/api/security/keys").header("QM-Sec-Rid", "not-a-uuid")).andReturn().getResponse().getHeader("QM-Sec-Rid")).isEqualTo("-");
    }

    @Test
    void theKeyRingOfTheRunningApplicationIsTheOneOnDisk() {
        assertThat(keys.available()).isTrue();
        assertThat(keys.currentEncKey().kid()).isEqualTo("srv-enc-2026-12-01");
        assertThat(keys.currentSignKey().kid()).isEqualTo("srv-sign-2026-12-01");
    }

    @Test
    void theSettingsScreenShowsTheSwitchAndTheEffectiveModes() throws Exception {
        // Phase 16.6: the settings screen route is group 1 (sealed), so this test works through the settings service the screen uses
        assertThat(keys.available()).isTrue();
        assertThat(settings.effective().modeGroup1()).isEqualTo("enforce");
        assertThat(settings.effective().modeGroup2()).isEqualTo("report-only");
        // stricter admin value flows into the published key set
        settings.update(new SecuritySettings.Update(null, "enforce", null, null, null, null), anyUserId());
        try {
            JsonNode set = json.readTree(mvc.perform(rq("/api/security/keys")).andReturn().getResponse().getContentAsByteArray());
            assertThat(set.at("/modes/group2").asText()).isEqualTo("enforce");
        } finally {
            settings.update(new SecuritySettings.Update(null, "config", null, null, null, null), anyUserId());
        }
    }

    long anyUserId() {
        return jdbc.queryForObject("select min(user_id) from users", Long.class);
    }

    @Test
    void reportOnlyWatchWarnsBeforeTheEndDateAndAfterItAlertsDailyButStaysReportOnly() {
        assertThat(watch.check(UNTIL.minusDays(8))).isEqualTo(ReportOnlyWatch.State.OK);
        assertThat(count("select count(*) from security_audit_log where event like 'QMSEC_REPORT_ONLY%'")).isZero();

        assertThat(watch.check(UNTIL.minusDays(7))).isEqualTo(ReportOnlyWatch.State.ENDING);
        assertThat(watch.check(UNTIL)).isEqualTo(ReportOnlyWatch.State.ENDING);
        assertThat(count("select count(*) from security_audit_log where event = 'QMSEC_REPORT_ONLY_ENDING'")).isEqualTo(2);

        assertThat(watch.check(UNTIL.plusDays(1))).isEqualTo(ReportOnlyWatch.State.OVERDUE);
        assertThat(watch.check(UNTIL.plusDays(40))).isEqualTo(ReportOnlyWatch.State.OVERDUE);
        assertThat(count("select count(*) from security_audit_log where event = 'QMSEC_REPORT_ONLY_OVERDUE'")).isEqualTo(2);
        assertThat(jdbc.queryForObject("select detail from security_audit_log where event = 'QMSEC_REPORT_ONLY_OVERDUE' order by id desc limit 1", String.class))
                .contains("group2").contains("daysOverdue=" + 40 + "").contains(UNTIL.toString());

        // fail open: after the date the mode did not change by itself
        assertThat(settings.effective().modeGroup2()).isEqualTo("report-only");
        assertThat(settings.effective().modeGroup1()).isEqualTo("enforce");
    }

    @Test
    void whenEveryGroupEnforcesThereIsNothingToWatch() throws Exception {
        settings.update(new SecuritySettings.Update(null, "enforce", null, null, null, null), anyUserId());
        try {
            assertThat(watch.check(UNTIL.plusDays(100))).isEqualTo(ReportOnlyWatch.State.NOT_APPLICABLE);
        } finally {
            settings.update(new SecuritySettings.Update(null, "config", null, null, null, null), anyUserId());
        }
    }
}
