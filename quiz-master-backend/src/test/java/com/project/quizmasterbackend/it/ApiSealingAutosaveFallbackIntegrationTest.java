package com.project.quizmasterbackend.it;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Q4 fallback (spec 12.1, {@code security.api.autosave-sign-only=true}): exam autosave routes become sign-only in BOTH directions, every other
 * group 1 route stays locked. The switch is a server setting; an admin screen can only keep it off (TM-4).
 */
@Import(SealTestController.class)
class ApiSealingAutosaveFallbackIntegrationTest extends SealingTestBase {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws IOException {
        securityProps(registry, "security.api.autosave-sign-only", "true");
    }

    @Test
    void autosaveIsSignOnlyWhileOtherGroupOneRoutesStayLocked() throws Exception {
        SealClient.Spec signOnly = autosave("{\"a\":1}");
        signOnly.encrypt = false;
        signOnly.wantEncryptedAnswer = false;
        SealClient.Opened o = call(client, signOnly);
        assertThat(o.status()).isEqualTo(200);
        assertThat(o.verified()).isTrue();
        assertThat(o.encrypted()).isFalse();
        assertThat(o.raw().getContentType()).startsWith("application/json");
        assertThat(o.json().at("/echo/a").asInt()).isEqualTo(1);
        // an encrypted autosave is still accepted (stronger than required), and its answer is sign-only because the route says so
        SealClient.Opened enc = call(client, autosave("{\"a\":2}"));
        assertThat(enc.status()).isEqualTo(200);
        assertThat(enc.encrypted()).isFalse();
        // a tampered sign-only autosave is still refused (the signature is not optional)
        SealClient.Spec bad = autosave("{\"a\":3}");
        bad.encrypt = false;
        bad.bodyTamper = b -> b[0] = "{\"a\":4}".getBytes();
        assertThat(call(client, bad).code()).isEqualTo("SEC_SIGNATURE_INVALID");
        // submit stays encrypted
        SealClient.Spec submit = spec(HttpMethod.POST, "/api/attempts/qmtest/submit").json("{}");
        assertThat(call(client, submit).status()).isEqualTo(428);
        // the published policy shows the switch
        String keys = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/security/keys")).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(keys).get("autosaveSignOnly").asBoolean()).isTrue();
    }
}
