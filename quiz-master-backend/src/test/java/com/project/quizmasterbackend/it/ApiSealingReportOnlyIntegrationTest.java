package com.project.quizmasterbackend.it;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import com.project.quizmasterbackend.apisec.QmSecAlerts;
import com.project.quizmasterbackend.apisec.SecuritySettings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phases 16.6 to 16.8 in the default roll-out modes (group 1 enforce, group 2 report-only, spec 12.1): report-only logs what it would refuse and lets the
 * call through (TC-07, TC-23), an admin can tighten it to enforce (TC-28 direction), and a smoke measurement of the cost of 100 sealed exam autosaves.
 */
@Import(SealTestController.class)
class ApiSealingReportOnlyIntegrationTest extends SealingTestBase {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws IOException {
        securityProps(registry);
    }

    @Autowired SecuritySettings settings;
    @Autowired QmSecAlerts alerts;

    @Test
    void reportOnlyLogsOneLinePerWouldBeRefusalAndContinues() throws Exception {                 // TC-07, TC-23
        SealClient.Spec bad = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{\"x\":1}");
        bad.bodyTamper = b -> b[0] = "{\"x\":2}".getBytes(StandardCharsets.UTF_8);
        SealClient.Opened o = call(client, bad);
        assertThat(o.status()).isEqualTo(200);                                                     // group 2 is report-only by default
        assertThat(o.json().at("/echo/x").asInt()).isEqualTo(2);
        assertThat(o.verified()).isTrue();                                                         // the answer is still sealed
        List<String> lines = failLines();
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).matches("QMSEC event=fail code=SEC_SIGNATURE_INVALID group=2 mode=report-only enforced=false user=" + alice.id()
                + " ckid=dev-sig-[A-Za-z0-9_-]{22} method=POST route=/api/\\*\\* rid=[0-9a-f-]{36}");
        assertThat(lines.get(0)).doesNotContain("Bearer").doesNotContain(alice.token()).doesNotContain("x");
    }

    @Test
    void reportOnlyLetsAnUnsealedCallThroughAndLeavesTheAnswerAlone() throws Exception {
        SealClient.Spec plain = spec(HttpMethod.GET, "/api/reports/qmtest/plain?q=1");
        plain.noEnvelope = true;
        MockHttpServletResponse r = raw(client, plain);
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getHeaderNames()).noneMatch(n -> n.toLowerCase().startsWith("qm-sec-"));
        assertThat(json.readTree(r.getContentAsString()).get("q").asText()).isEqualTo("1");
        assertThat(failLines()).hasSize(1);
        assertThat(failLines().get(0)).contains("code=SEC_REQUIRED").contains("enforced=false");
    }

    @Test
    void aReplayAndAStaleTimestampOnlyLogInReportOnly() throws Exception {
        SealClient.Spec s = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        SealClient.Call c = client.build(s);
        assertThat(mvc.perform(c.builder()).andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(mvc.perform(c.builder()).andReturn().getResponse().getStatus()).isEqualTo(200);   // would be SEC_REPLAY
        SealClient.Spec stale = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        stale.ts = System.currentTimeMillis() - 500_000;
        assertThat(call(client, stale).status()).isEqualTo(200);
        assertThat(failLines()).anyMatch(l -> l.contains("code=SEC_REPLAY")).anyMatch(l -> l.contains("code=SEC_STALE"));
    }

    @Test
    void reportOnlyStillRefusesWhatCannotBeProcessed() throws Exception {
        SealClient.Spec bad = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        bad.headerTamper = h -> h.put("QM-Sec-Alg", "nope");
        SealClient.Opened o = call(client, bad);
        assertThat(o.status()).isEqualTo(400);
        assertThat(o.code()).isEqualTo("SEC_ENVELOPE_INVALID");
    }

    @Test
    void anAdminMayTightenGroupTwoToEnforce() throws Exception {
        settings.update(new SecuritySettings.Update(null, "enforce", null, null, null, null), alice.id());
        try {
            SealClient.Spec bad = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{\"x\":1}");
            bad.bodyTamper = b -> b[0] = "{\"x\":2}".getBytes(StandardCharsets.UTF_8);
            assertThat(call(client, bad).code()).isEqualTo("SEC_SIGNATURE_INVALID");
            SealClient.Spec plain = spec(HttpMethod.GET, "/api/reports/qmtest/plain");
            plain.noEnvelope = true;
            assertThat(raw(client, plain).getStatus()).isEqualTo(428);
        } finally {
            settings.update(new SecuritySettings.Update(null, "config", null, null, null, null), alice.id());
        }
        assertThat(failLines().stream().filter(l -> l.contains("enforced=true"))).isNotEmpty();
        SealClient.Spec relaxed = spec(HttpMethod.GET, "/api/reports/qmtest/plain");
        relaxed.noEnvelope = true;
        assertThat(raw(client, relaxed).getStatus()).isEqualTo(200);                              // back to the configured mode
    }

    @Test
    void sealedAutosavesAddAnAcceptableDelayOnTheServer() throws Exception {
        int n = 100;
        long[] sealed = new long[n], plain = new long[n];
        for (int i = 0; i < 5; i++) call(client, autosave("{\"a\":" + i + "}"));                  // warm-up
        for (int i = 0; i < n; i++) {
            SealClient.Call c = client.build(autosave("{\"answer\":\"" + "x".repeat(200) + "\",\"i\":" + i + "}"));
            long t = System.nanoTime();
            MockHttpServletResponse res = mvc.perform(c.builder()).andReturn().getResponse();
            sealed[i] = System.nanoTime() - t;
            assertThat(res.getStatus()).isEqualTo(200);
        }
        for (int i = 0; i < n; i++) {
            SealClient.Spec p = spec(HttpMethod.GET, "/api/reports/qmtest/plain?q=" + i);
            p.noEnvelope = true;
            SealClient.Call c = client.build(p);
            long t = System.nanoTime();
            mvc.perform(c.builder()).andReturn();
            plain[i] = System.nanoTime() - t;
        }
        Arrays.sort(sealed);
        Arrays.sort(plain);
        double p95Sealed = sealed[(int) (n * 0.95) - 1] / 1e6, p95Plain = plain[(int) (n * 0.95) - 1] / 1e6;
        System.out.printf("QMSEC perf: 100 sealed autosaves, server side: p50=%.1f ms p95=%.1f ms; unsealed p50=%.1f ms p95=%.1f ms; overhead at p95=%.1f ms%n",
                sealed[n / 2] / 1e6, p95Sealed, plain[n / 2] / 1e6, p95Plain, p95Sealed - p95Plain);
        assertThat(p95Sealed - p95Plain).as("p95 overhead of verify + nonce + decrypt + seal + lock on the server (ms)").isLessThan(250.0);
        assertThat(p95Sealed).isLessThan(400.0);
    }
}
