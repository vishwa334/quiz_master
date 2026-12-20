package com.project.quizmasterbackend.it;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.apisec.DeviceService;
import com.project.quizmasterbackend.apisec.FailureGuard;
import com.project.quizmasterbackend.apisec.QmSecAlerts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shared set-up of the Phase 16.6 to 16.8 integration tests: the switch ON with the published TEST ONLY server keys in a temporary folder, one signed-in
 * person with a registered and activated device (see {@link SealClient}), and a capture of the QMSEC log lines.
 */
abstract class SealingTestBase extends LearningTestBase {

    static Path keyDir;
    static final LocalDate UNTIL = LocalDate.now().plusDays(10);

    /** Properties of the switched-on server; {@code more} are name/value pairs. */
    static void securityProps(DynamicPropertyRegistry registry, String... more) throws IOException {
        if (keyDir == null) {
            keyDir = Files.createTempDirectory("qm-sec-keys-sealing");
            for (String[] f : new String[][]{{"TEST-ONLY-server-enc.private.pem", "srv-enc-2026-12-01.pem"}, {"TEST-ONLY-server-sign.private.pem", "srv-sign-2026-12-01.pem"}}) {
                try (InputStream in = SealingTestBase.class.getResourceAsStream("/qmsec/test-only-keys/" + f[0])) {
                    Files.write(keyDir.resolve(f[1]), in.readAllBytes());
                }
            }
        }
        registry.add("qmtest.routes", () -> "true");
        registry.add("security.api.enabled", () -> "true");
        registry.add("security.api.key-dir", () -> keyDir.toString());
        registry.add("security.api.allow-test-keys", () -> "true");
        registry.add("security.api.report-only-until", UNTIL::toString);
        registry.add("security.api.key-cache-ttl-seconds", () -> "2");
        for (int i = 0; i + 1 < more.length; i += 2) {
            String value = more[i + 1];
            registry.add(more[i], () -> value);
        }
    }

    @Autowired DeviceService devices;
    @Autowired FailureGuard guard;

    Person alice;
    SealClient client;
    final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private Logger alertLogger;

    @BeforeAll
    void enrollAlice() throws Exception {
        DeviceTestSupport.warm(10);
        alice = registerUser();
        client = enroll(alice);
    }

    @AfterAll
    void cleanSettings() {
        jdbc.update("delete from platform_setting where setting_key like 'security.%'");
    }

    @BeforeEach
    void attachLog() {
        alertLogger = (Logger) org.slf4j.LoggerFactory.getLogger(QmSecAlerts.class);
        logs.list.clear();
        logs.start();
        alertLogger.addAppender(logs);
        guard.reset();
        SealTestController.SUBMITS.set(0);
    }

    @AfterEach
    void detachLog() {
        alertLogger.detachAppender(logs);
    }

    // ---------------------------------------------------------------- helpers

    SealClient enroll(Person p) throws Exception {
        JsonNode c = post(p.token(), "/api/security/devices/challenges", Map.of("purpose", "REGISTER"), 201);
        DeviceTestSupport.Dev dev = new DeviceTestSupport.Dev();
        JsonNode r = post(p.token(), "/api/security/devices", dev.registration("REGISTER", c.get("challengeId").asText(), c.get("challenge").asText(), null, "Test browser"), 201);
        String secret = dev.secretOf(r.get("encProof").asText());
        MockHttpServletResponse res = mvc.perform(dev.sealedPost("/api/security/devices/" + r.get("deviceId").asText() + "/activate", "{\"encProof\":\"" + secret + "\"}", p.token())).andReturn().getResponse();
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
        return new SealClient(dev, p.token());
    }

    SealClient.Spec spec(HttpMethod m, String url) {
        SealClient.Spec s = new SealClient.Spec();
        s.method = m;
        s.url = url;
        return s;
    }

    SealClient.Opened call(SealClient c, SealClient.Spec s) throws Exception {
        SealClient.Call call = c.build(s);
        return c.open(mvc.perform(call.builder()).andReturn().getResponse(), call.sent());
    }

    MockHttpServletResponse raw(SealClient c, SealClient.Spec s) throws Exception {
        return mvc.perform(c.build(s).builder()).andReturn().getResponse();
    }

    /** Row 12: an encrypted exam autosave to the test route. */
    SealClient.Spec autosave(String json) {
        SealClient.Spec s = spec(HttpMethod.PUT, "/api/attempts/qmtest/answers/7").json(json);
        s.encrypt = true;
        return s;
    }

    int nonceRows() {
        return count("select count(*) from api_nonces");
    }

    List<String> failLines() {
        List<String> out = new ArrayList<>();
        for (ILoggingEvent e : logs.list) if (e.getFormattedMessage().startsWith("QMSEC event=fail")) out.add(e.getFormattedMessage());
        return out;
    }
}
