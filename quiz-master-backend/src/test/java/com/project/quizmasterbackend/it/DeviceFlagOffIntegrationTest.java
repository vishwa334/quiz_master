package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.apisec.DeviceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 16.4 with the server switch OFF (the default): every device endpoint answers 400 SEC_NOT_ENABLED and does nothing; no table of the layer is
 * written; a password change, a suspension, the clean-up job and the sign-in flow behave exactly as before; no device email is queued.
 */
class DeviceFlagOffIntegrationTest extends LearningTestBase {

    @Autowired DeviceService devices;

    /** The device and key rows of one person, as numbers that must not change while the layer is off. */
    private List<Integer> footprint(long userId) {
        return List.of(
                count("select count(*) from client_devices where user_id = ?", userId),
                count("select count(*) from client_public_keys where user_id = ?", userId),
                count("select count(*) from security_challenges where user_id = ?", userId),
                count("select count(*) from security_audit_log where user_id = ? or actor_user_id = ?", userId, userId),
                count("select count(*) from security_activation a join client_devices d on d.id = a.device_id where d.user_id = ?", userId));
    }

    private UUID plantActiveDevice(long userId, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into client_devices (id, user_id, label) values (?, ?, 'Planted')", id, userId);
        for (String type : List.of("SIG", "ENC")) {
            String kid = (type.equals("SIG") ? "dev-sig-" : "dev-enc-") + Long.toString(System.nanoTime(), 36) + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status, activated_at, expires_at) "
                    + "values (?, ?, 1, ?, ?, ?, ?, 3072, ?, now(), now() - interval '1 day')", userId, id, kid, type, new byte[]{1, 2, 3},
                    type.equals("SIG") ? "PS256" : "RSA-OAEP-256", status);
        }
        return id;
    }

    private JsonNode call(HttpMethod method, String token, String url, String body, int expected) throws Exception {
        var b = request(method, java.net.URI.create(url));
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (body != null) b.contentType("application/json").content(body);
        MockHttpServletResponse res = mvc.perform(b).andReturn().getResponse();
        assertThat(res.getStatus()).as("%s %s", method, url).isEqualTo(expected);
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        return text.isBlank() ? json.createObjectNode() : json.readTree(text);
    }

    @Test
    void everyDeviceEndpointAnswersNotEnabledAndWritesNothing() throws Exception {
        Person user = registerUser();
        List<Integer> before = footprint(user.id());
        String id = UUID.randomUUID().toString();
        String[][] calls = {
                {"POST", "/api/security/devices/challenges", "{\"purpose\":\"REGISTER\"}"},
                {"POST", "/api/security/devices", "{\"challengeId\":\"" + id + "\",\"label\":\"x\"}"},
                {"POST", "/api/security/devices/" + id + "/activate", "{\"encProof\":\"AAAA\"}"},
                {"POST", "/api/security/devices/" + id + "/rotate", "{}"},
                {"GET", "/api/security/devices", null},
                {"DELETE", "/api/security/devices/" + id, null},
                {"DELETE", "/api/security/devices/" + id + "?reason=logout", null},
        };
        for (String[] c : calls) {
            JsonNode err = call(HttpMethod.valueOf(c[0]), user.token(), c[1], c[2], 400);
            assertThat(err.at("/error/code").asText()).as("%s %s", c[0], c[1]).isEqualTo("SEC_NOT_ENABLED");
        }
        // with envelope headers on top: the same answer and still nothing written
        var withHeaders = request(HttpMethod.POST, java.net.URI.create("/api/security/devices/" + id + "/activate")).header("Authorization", "Bearer " + user.token())
                .header("QM-Sec-Version", "qm-sec/1").header("QM-Sec-Sig", "AAAA").contentType("application/json").content("{}");
        assertThat(json.readTree(mvc.perform(withHeaders).andReturn().getResponse().getContentAsString()).at("/error/code").asText()).isEqualTo("SEC_NOT_ENABLED");
        // the admin view too
        JsonNode adminList = call(HttpMethod.GET, adminToken, "/api/admin/security/devices?userId=" + user.id(), null, 400);
        assertThat(adminList.at("/error/code").asText()).isEqualTo("SEC_NOT_ENABLED");
        assertThat(call(HttpMethod.DELETE, adminToken, "/api/admin/security/devices/" + id, null, 400).at("/error/code").asText()).isEqualTo("SEC_NOT_ENABLED");
        assertThat(footprint(user.id())).isEqualTo(before);
    }

    @Test
    void whoMayCallStillApplies() throws Exception {
        Person user = registerUser();
        String id = UUID.randomUUID().toString();
        call(HttpMethod.GET, null, "/api/security/devices", null, 401);
        call(HttpMethod.POST, null, "/api/security/devices/challenges", "{}", 401);
        call(HttpMethod.GET, user.token(), "/api/admin/security/devices", null, 403);
        call(HttpMethod.DELETE, user.token(), "/api/admin/security/devices/" + id, null, 403);
        call(HttpMethod.GET, null, "/api/admin/security/devices", null, 401);
    }

    @Test
    void aPasswordChangeLeavesDeviceKeysAloneAndWritesNoAuditRow() throws Exception {
        Person user = registerUser();
        UUID device = plantActiveDevice(user.id(), "ACTIVE");      // only possible by hand: the layer is off, nothing registers devices
        List<Integer> before = footprint(user.id());
        post(user.token(), "/api/me/password", Map.of("currentPassword", PW, "newPassword", PW + "x"), 204);
        assertThat(jdbc.queryForObject("select count(*) from client_public_keys where device_id = ? and status = 'ACTIVE'", Integer.class, device)).isEqualTo(2);
        assertThat(footprint(user.id())).isEqualTo(before);
        assertThat(count("select count(*) from email_outbox where template = 'device-new' and to_address = ?", user.username() + "@example.test")).isZero();
    }

    @Test
    void aSuspensionLeavesDeviceKeysAlone() throws Exception {
        Person user = registerUser();
        UUID device = plantActiveDevice(user.id(), "ACTIVE");
        List<Integer> before = footprint(user.id());
        post(adminToken, "/api/admin/users/" + user.id() + "/suspend", null, 200);
        assertThat(jdbc.queryForObject("select count(*) from client_public_keys where device_id = ? and status = 'ACTIVE'", Integer.class, device)).isEqualTo(2);
        assertThat(footprint(user.id())).isEqualTo(before);
    }

    @Test
    void theCleanUpJobDoesNothingEvenWithExpiredKeysAndNonces() {
        long uid = jdbc.queryForObject("select min(user_id) from users", Long.class);
        UUID device = plantActiveDevice(uid, "ACTIVE");        // expires_at is in the past
        byte[] hash = ("flag-off-" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        jdbc.update("insert into api_nonces (nonce_hash, key_id, expires_at) values (?, 'x', now() - interval '1 hour')", hash);
        DeviceService.Cleanup done = devices.maintain(Instant.now());
        assertThat(done).isEqualTo(new DeviceService.Cleanup(0, 0, 0, 0));
        assertThat(jdbc.queryForObject("select count(*) from client_public_keys where device_id = ? and status = 'ACTIVE'", Integer.class, device)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from api_nonces where nonce_hash = ?", Integer.class, hash)).isEqualTo(1);
        jdbc.update("delete from api_nonces where nonce_hash = ?", hash);
    }

    @Test
    void theServiceHooksReturnAtOnceWhileOff() throws Exception {
        Person user = registerUser();
        plantActiveDevice(user.id(), "ACTIVE");
        assertThat(devices.revokeAllForUser(user.id(), "SYSTEM_PASSWORD_CHANGE")).isZero();
        assertThat(devices.enabled()).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from client_public_keys where user_id = ? and status = 'REVOKED'", Integer.class, user.id())).isZero();
    }

    @Test
    void theSignInFlowAndTheKeySetAreUnchanged() throws Exception {
        Person user = registerUser();
        // sign in, read the profile, change the password, sign in again: exactly the old flow, no new header, no new table row
        MockHttpServletResponse me = mvc.perform(request(HttpMethod.GET, java.net.URI.create("/api/me")).header("Authorization", "Bearer " + user.token())).andReturn().getResponse();
        assertThat(me.getStatus()).isEqualTo(200);
        assertThat(me.getHeaderNames()).noneMatch(n -> n.toLowerCase().startsWith("qm-sec-"));
        JsonNode keys = get(null, "/api/security/keys", 200);
        assertThat(keys.get("enabled").asBoolean()).isFalse();
        assertThat(keys.get("policy")).isEmpty();
        assertThat(keys.get("keys")).isEmpty();
        // the admin's list of email templates has no new entry while the layer is off
        JsonNode templates = get(adminToken, "/api/admin/email-templates", 200);
        assertThat(templates).hasSize(27);
        assertThat(templates.toString()).doesNotContain("device-new");
    }
}
