package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.apisec.Base64Url;
import com.project.quizmasterbackend.apisec.CanonicalString;
import com.project.quizmasterbackend.apisec.DeviceService;
import com.project.quizmasterbackend.apisec.QmSecCrypto;
import com.project.quizmasterbackend.apisec.RsaKeys;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 16.4 with the server switch ON (published TEST ONLY server keys in a temporary folder): challenge, registration with proof of possession,
 * activation, listing with cursors, rotation, revoking (owner, sign-out, admin, password change, suspension), the limits, the clean-up and the audit.
 */
class DeviceIntegrationTest extends LearningTestBase {

    static Path keyDir;
    static final LocalDate UNTIL = LocalDate.now().plusDays(10);

    static void copy(String resource, String target) throws IOException {
        try (InputStream in = DeviceIntegrationTest.class.getResourceAsStream("/qmsec/test-only-keys/" + resource)) {
            Files.write(keyDir.resolve(target), in.readAllBytes());
        }
    }

    @DynamicPropertySource
    static void securityProps(DynamicPropertyRegistry registry) throws IOException {
        if (keyDir == null) {
            keyDir = Files.createTempDirectory("qm-sec-keys-devices");
            copy("TEST-ONLY-server-enc.private.pem", "srv-enc-2026-12-01.pem");
            copy("TEST-ONLY-server-sign.private.pem", "srv-sign-2026-12-01.pem");
        }
        registry.add("security.api.enabled", () -> "true");
        registry.add("security.api.key-dir", () -> keyDir.toString());
        registry.add("security.api.allow-test-keys", () -> "true");
        registry.add("security.api.report-only-until", UNTIL::toString);
        // Phase 16.6: these tests call group 1 routes (password change, platform settings) without a seal; report-only lets them through (the sealing tests are ApiSealing*IntegrationTest)
        registry.add("security.api.mode.group1", () -> "report-only");
    }

    @Autowired DeviceService devices;
    @Autowired com.project.quizmasterbackend.services.AuthTokenService tokens;

    @BeforeAll
    void warmKeys() {
        DeviceTestSupport.warm(16);
    }

    @AfterAll
    void cleanSettings() {
        jdbc.update("delete from platform_setting where setting_key like 'security.%'");
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode challenge(String token, String purpose, int expected) throws Exception {
        return post(token, "/api/security/devices/challenges", Map.of("purpose", purpose), expected);
    }

    /** Register a fresh device: challenge, PoP, 201 PENDING. */
    private record Reg(DeviceTestSupport.Dev dev, JsonNode answer) {
        String id() {
            return answer.get("deviceId").asText();
        }
    }

    private Reg register(String token, String label) throws Exception {
        JsonNode c = challenge(token, "REGISTER", 201);
        DeviceTestSupport.Dev dev = new DeviceTestSupport.Dev();
        JsonNode r = post(token, "/api/security/devices", dev.registration("REGISTER", c.get("challengeId").asText(), c.get("challenge").asText(), null, label), 201);
        return new Reg(dev, r);
    }

    private MockHttpServletResponse activate(Reg r, String token, String secret) throws Exception {
        return mvc.perform(r.dev().sealedPost("/api/security/devices/" + r.id() + "/activate", "{\"encProof\":\"" + secret + "\"}", token)).andReturn().getResponse();
    }

    private Reg registerAndActivate(String token, String label) throws Exception {
        Reg r = register(token, label);
        MockHttpServletResponse res = activate(r, token, r.dev().secretOf(r.answer().get("encProof").asText()));
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
        return r;
    }

    private String errorCode(MockHttpServletResponse res) throws Exception {
        return json.readTree(res.getContentAsString(StandardCharsets.UTF_8)).at("/error/code").asText();
    }

    private String status(String deviceId) {
        return jdbc.queryForObject("select status from client_public_keys where device_id = ?::uuid and key_type = 'SIG' order by key_set_no desc limit 1", String.class, deviceId);
    }

    private void plant(long userId, int n, String status) {
        for (int i = 0; i < n; i++) {
            UUID id = UUID.randomUUID();
            jdbc.update("insert into client_devices (id, user_id, label, created_at) values (?, ?, ?, now() - (? || ' minutes')::interval)", id, userId, "Planted " + i, Integer.toString(60 - i));
            for (String type : List.of("SIG", "ENC")) {
                String kid = (type.equals("SIG") ? "dev-sig-" : "dev-enc-") + UUID.randomUUID().toString().replace("-", "").substring(0, 22);
                jdbc.update("insert into client_public_keys (user_id, device_id, key_set_no, key_id, key_type, public_key, algorithm, modulus_bits, status, activated_at, expires_at) "
                        + "values (?, ?, 1, ?, ?, ?, ?, 3072, ?, now(), now() + interval '30 days')", userId, id, kid, type, new byte[]{1}, type.equals("SIG") ? "PS256" : "RSA-OAEP-256", status);
            }
        }
    }

    // ---------------------------------------------------------------- challenge

    @Test
    void aChallengeIsOneTimeRandomAndLimitedPerHour() throws Exception {
        Person u = registerUser();
        JsonNode a = challenge(u.token(), "REGISTER", 201), b = challenge(u.token(), "ROTATE", 201);
        assertThat(a.get("challengeId").asText()).matches("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$");
        assertThat(Base64Url.decode(a.get("challenge").asText())).hasSize(32);
        assertThat(a.get("challenge").asText()).isNotEqualTo(b.get("challenge").asText());
        assertThat(a.get("expiresAt").asText()).matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$");
        assertThat(Instant.parse(a.get("expiresAt").asText())).isBetween(Instant.now().plusSeconds(290), Instant.now().plusSeconds(301));
        assertThat(code(challenge(u.token(), "BOGUS", 400))).isEqualTo("VALIDATION_FAILED");
        for (int i = 0; i < 8; i++) challenge(u.token(), "REGISTER", 201);          // 10 so far
        MockHttpServletResponse res = mvc.perform(request(HttpMethod.POST, java.net.URI.create("/api/security/devices/challenges")).header("Authorization", "Bearer " + u.token())
                .contentType("application/json").content("{\"purpose\":\"REGISTER\"}")).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(errorCode(res)).isEqualTo("SEC_RATE_LIMITED");
        assertThat(Integer.parseInt(res.getHeader("Retry-After"))).isBetween(1, 3600);
        // another person is not affected
        challenge(registerUser().token(), "REGISTER", 201);
    }

    // ---------------------------------------------------------------- the whole life of a device

    @Test
    void registerActivateListRotateAndRevokeFollowTheStateMachine() throws Exception {
        Person u = registerUser();
        Reg r = register(u.token(), "Chrome on Windows");
        assertThat(r.answer().get("status").asText()).isEqualTo("PENDING");
        assertThat(r.answer().get("sigKid").asText()).isEqualTo(r.dev().sigKid);
        assertThat(r.answer().get("encKid").asText()).isEqualTo(r.dev().encKid);
        assertThat(r.answer().get("activateBy").asText()).matches("^\\d{4}-\\d{2}-\\d{2}T.*Z$");
        assertThat(status(r.id())).isEqualTo("PENDING");
        // no private material is stored anywhere; only SHA-256 of the secret
        assertThat(jdbc.queryForObject("select count(*) from security_activation where device_id = ?::uuid and octet_length(secret_hash) = 32", Integer.class, r.id())).isEqualTo(1);
        // the proof decrypts to a 32-byte secret whose hash is the stored one
        String secret = r.dev().secretOf(r.answer().get("encProof").asText());
        byte[] stored = jdbc.queryForObject("select secret_hash from security_activation where device_id = ?::uuid", byte[].class, r.id());
        assertThat(QmSecCrypto.sha256(Base64Url.decode(secret))).isEqualTo(stored);

        // activation sealed by the new signing key; the answer is sealed by the server
        MockHttpServletResponse res = activate(r, u.token(), secret);
        assertThat(res.getStatus()).isEqualTo(200);
        JsonNode dev = json.readTree(res.getContentAsByteArray());
        assertThat(dev.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(dev.get("label").asText()).isEqualTo("Chrome on Windows");
        assertThat(dev.get("revokedAt").isNull()).isTrue();
        assertThat(Instant.parse(dev.get("expiresAt").asText())).isBetween(Instant.now().plusSeconds(89L * 86400), Instant.now().plusSeconds(91L * 86400));
        assertThat(res.getHeader("QM-Sec-Kid")).isEqualTo("srv-sign-2026-12-01");
        assertThat(res.getHeader("QM-Sec-Ckid")).isEqualTo(r.dev().sigKid);
        assertThat(res.getHeader("QM-Sec-Alg")).isEqualTo("-|-|PS256");
        CanonicalString canonical = CanonicalString.response("-|-|PS256", res.getHeader("QM-Sec-Kid"), r.dev().sigKid, null, "POST", "/api/security/devices/" + r.id() + "/activate", "-",
                res.getHeader("QM-Sec-Ts"), res.getHeader("QM-Sec-Resp-Id"), res.getHeader("QM-Sec-Rid"), 200, "application/json", null, null, QmSecCrypto.sha256B64(res.getContentAsByteArray()));
        assertThat(QmSecCrypto.pssVerify(RsaKeys.parsePublicSpki(Base64Url.decode(get(null, "/api/security/keys", 200).get("keys").get(1).get("spki").asText())),
                canonical.bytes(), Base64Url.decode(res.getHeader("QM-Sec-Sig")))).isTrue();
        // a second activation: the key set is not PENDING any more
        assertThat(activate(r, u.token(), secret).getStatus()).isEqualTo(403);

        // list
        JsonNode list = get(u.token(), "/api/security/devices", 200);
        assertThat(list.get("items")).hasSize(1);
        assertThat(list.get("nextCursor").isNull()).isTrue();
        assertThat(list.at("/items/0/deviceId").asText()).isEqualTo(r.id());
        assertThat(list.at("/items/0/status").asText()).isEqualTo("ACTIVE");
        assertThat(list.toString()).doesNotContain("encProof").doesNotContain("public").doesNotContain("secret");

        // the new-device mail is queued once, after the first activation only
        assertThat(count("select count(*) from email_outbox where template = 'device-new' and to_address = ?", u.username() + "@example.test")).isEqualTo(1);

        // rotation: sealed by the current ACTIVE key, registers the next set as PENDING
        JsonNode c2 = challenge(u.token(), "ROTATE", 201);
        DeviceTestSupport.Dev next = new DeviceTestSupport.Dev();
        String rotateBody = json.writeValueAsString(next.registration("ROTATE", c2.get("challengeId").asText(), c2.get("challenge").asText(), r.id(), "ignored"));
        MockHttpServletResponse rot = mvc.perform(r.dev().sealedPost("/api/security/devices/" + r.id() + "/rotate", rotateBody, u.token())).andReturn().getResponse();
        assertThat(rot.getStatus()).as(rot.getContentAsString()).isEqualTo(201);
        JsonNode rotated = json.readTree(rot.getContentAsByteArray());
        assertThat(rotated.get("deviceId").asText()).isEqualTo(r.id());
        assertThat(rotated.get("status").asText()).isEqualTo("PENDING");
        assertThat(rot.getHeader("QM-Sec-Sig")).isNotBlank();
        assertThat(get(u.token(), "/api/security/devices", 200).at("/items/0/status").asText()).as("the old key set still serves").isEqualTo("ACTIVE");
        // the new set activates, sealed by the NEW signing key; the old one retires
        Reg reg2 = new Reg(next, rotated);
        assertThat(activate(reg2, u.token(), next.secretOf(rotated.get("encProof").asText())).getStatus()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select status from client_public_keys where key_id = ?", String.class, r.dev().sigKid)).isEqualTo("RETIRING");
        assertThat(jdbc.queryForObject("select status from client_public_keys where key_id = ?", String.class, next.sigKid)).isEqualTo("ACTIVE");
        assertThat(count("select count(*) from email_outbox where template = 'device-new' and to_address = ?", u.username() + "@example.test")).as("no new-device mail for a rotation").isEqualTo(1);
        assertThat(get(u.token(), "/api/security/devices", 200).get("items")).hasSize(1);

        // revoke by the owner
        delete(u.token(), "/api/security/devices/" + r.id(), 204);
        assertThat(count("select count(*) from client_public_keys where device_id = ?::uuid and status = 'REVOKED' and revoked_by = 'USER' and revoked_at is not null", r.id())).isEqualTo(4);
        assertThat(get(u.token(), "/api/security/devices?status=REVOKED", 200).at("/items/0/revokedBy").asText()).isEqualTo("USER");
        delete(u.token(), "/api/security/devices/" + r.id(), 204);                  // idempotent
        // a revoked key can seal nothing any more
        Reg again = new Reg(next, rotated);
        assertThat(errorCode(activate(again, u.token(), "AAAA"))).isEqualTo("SEC_DEVICE_NOT_REGISTERED");

        // every transition has an audit row, none with key material
        List<String> events = jdbc.queryForList("select event || ':' || coalesce(from_state, '-') || '>' || to_state from security_audit_log where device_id = ?::uuid and event like 'DEVICE_%' order by id",
                String.class, r.id());
        assertThat(events).contains("DEVICE_REGISTERED:->PENDING", "DEVICE_ACTIVATED:PENDING>ACTIVE", "DEVICE_ROTATION_REQUESTED:->PENDING", "DEVICE_RETIRING:ACTIVE>RETIRING", "DEVICE_REVOKED:RETIRING>REVOKED",
                "DEVICE_REVOKED:ACTIVE>REVOKED");
        assertThat(count("select count(*) from security_audit_log where device_id = ?::uuid and (detail ilike '%PRIVATE%' or detail ilike '%secret%')", r.id())).isZero();
    }

    // ---------------------------------------------------------------- registration refusals

    @Test
    void aRegistrationNeedsAGoodProofAndNewKeys() throws Exception {
        Person u = registerUser(), other = registerUser();
        DeviceTestSupport.Dev dev = new DeviceTestSupport.Dev();
        // challenge of somebody else, unknown challenge, wrong purpose, replay of a used one
        JsonNode foreign = challenge(other.token(), "REGISTER", 201);
        assertThat(code(post(u.token(), "/api/security/devices", dev.registration("REGISTER", foreign.get("challengeId").asText(), foreign.get("challenge").asText(), null, "x"), 400))).isEqualTo("SEC_CHALLENGE_INVALID");
        assertThat(code(post(u.token(), "/api/security/devices", dev.registration("REGISTER", UUID.randomUUID().toString(), foreign.get("challenge").asText(), null, "x"), 400))).isEqualTo("SEC_CHALLENGE_INVALID");
        JsonNode rotateChallenge = challenge(u.token(), "ROTATE", 201);
        assertThat(code(post(u.token(), "/api/security/devices", dev.registration("REGISTER", rotateChallenge.get("challengeId").asText(), rotateChallenge.get("challenge").asText(), null, "x"), 400))).isEqualTo("SEC_CHALLENGE_INVALID");

        // a proof signed over another challenge text
        JsonNode c = challenge(u.token(), "REGISTER", 201);
        Map<String, Object> wrongPop = dev.registration("REGISTER", c.get("challengeId").asText(), Base64Url.encode(QmSecCrypto.randomBytes(32)), null, "x");
        assertThat(code(post(u.token(), "/api/security/devices", wrongPop, 400))).isEqualTo("SEC_REGISTRATION_INVALID");
        // that challenge is consumed even though the registration failed
        assertThat(code(post(u.token(), "/api/security/devices", dev.registration("REGISTER", c.get("challengeId").asText(), c.get("challenge").asText(), null, "x"), 400))).isEqualTo("SEC_CHALLENGE_INVALID");

        // kid that does not match the key, wrong algorithm name, swapped key purposes
        JsonNode c2 = challenge(u.token(), "REGISTER", 201);
        Map<String, Object> body = dev.registration("REGISTER", c2.get("challengeId").asText(), c2.get("challenge").asText(), null, "x");
        @SuppressWarnings("unchecked") Map<String, Object> sig = (Map<String, Object>) body.get("sigKey");
        sig.put("kid", "dev-sig-AAAAAAAAAAAAAAAAAAAAAA");
        assertThat(code(post(u.token(), "/api/security/devices", body, 400))).isEqualTo("SEC_REGISTRATION_INVALID");
        JsonNode c3 = challenge(u.token(), "REGISTER", 201);
        body = dev.registration("REGISTER", c3.get("challengeId").asText(), c3.get("challenge").asText(), null, "x");
        @SuppressWarnings("unchecked") Map<String, Object> enc = (Map<String, Object>) body.get("encKey");
        enc.put("alg", "PS256");
        assertThat(code(post(u.token(), "/api/security/devices", body, 400))).isEqualTo("SEC_REGISTRATION_INVALID");
        // a bad label is a field error
        JsonNode c4 = challenge(u.token(), "REGISTER", 201);
        assertThat(code(post(u.token(), "/api/security/devices", dev.registration("REGISTER", c4.get("challengeId").asText(), c4.get("challenge").asText(), null, ""), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(count("select count(*) from client_devices where user_id = ?", u.id())).isZero();
    }

    @Test
    void weakOrWrongTypeKeysAreRefused() throws Exception {
        Person u = registerUser();
        DeviceTestSupport.Dev good = new DeviceTestSupport.Dev();
        // a 2048-bit key, and a key whose SPKI says id-RSASSA-PSS: both are refused even with a correct proof
        KeyPair small = DeviceTestSupport.rsa(2048);
        KeyPairGenerator pssGen = KeyPairGenerator.getInstance("RSASSA-PSS");
        pssGen.initialize(3072);
        KeyPair pss = pssGen.generateKeyPair();
        for (byte[] spki : List.of(small.getPublic().getEncoded(), pss.getPublic().getEncoded())) {
            JsonNode c = challenge(u.token(), "REGISTER", 201);
            Map<String, Object> body = good.registration("REGISTER", c.get("challengeId").asText(), c.get("challenge").asText(), null, "x");
            @SuppressWarnings("unchecked") Map<String, Object> sig = (Map<String, Object>) body.get("sigKey");
            sig.put("spki", Base64Url.encode(spki));
            sig.put("kid", RsaKeys.clientKeyId(true, spki));
            assertThat(code(post(u.token(), "/api/security/devices", body, 400))).isEqualTo("SEC_REGISTRATION_INVALID");
        }
        // the same key twice (registering the key of an existing device again)
        Reg r = register(u.token(), "First");
        JsonNode c = challenge(u.token(), "REGISTER", 201);
        assertThat(code(post(u.token(), "/api/security/devices", r.dev().registration("REGISTER", c.get("challengeId").asText(), c.get("challenge").asText(), null, "Copy"), 400))).isEqualTo("SEC_REGISTRATION_INVALID");
    }

    // ---------------------------------------------------------------- activation

    @Test
    void threeWrongProofsRevokeTheKeySetAndALateProofExpiresIt() throws Exception {
        Person u = registerUser();
        Reg r = register(u.token(), "Wrong proofs");
        String wrong = Base64Url.encode(QmSecCrypto.randomBytes(32));
        for (int i = 0; i < 3; i++) assertThat(errorCode(activate(r, u.token(), wrong))).isEqualTo("SEC_ACTIVATION_INVALID");
        assertThat(status(r.id())).isEqualTo("REVOKED");
        assertThat(jdbc.queryForObject("select revoked_by from client_public_keys where device_id = ?::uuid and key_type = 'SIG'", String.class, r.id())).isEqualTo("ACTIVATION_FAILED");
        // the right proof is too late now
        assertThat(errorCode(activate(r, u.token(), r.dev().secretOf(r.answer().get("encProof").asText())))).isEqualTo("SEC_DEVICE_NOT_REGISTERED");

        Reg late = register(u.token(), "Late");
        String secret = late.dev().secretOf(late.answer().get("encProof").asText());
        jdbc.update("update security_activation set expires_at = now() - interval '1 second' where device_id = ?::uuid", late.id());
        assertThat(errorCode(activate(late, u.token(), secret))).isEqualTo("SEC_ACTIVATION_INVALID");
        assertThat(status(late.id())).isEqualTo("EXPIRED");
    }

    @Test
    void anActivationOrRotationCallMustBeSealedByTheRightKey() throws Exception {
        Person u = registerUser(), other = registerUser();
        Reg r = register(u.token(), "Sealed");
        String secret = r.dev().secretOf(r.answer().get("encProof").asText());
        String url = "/api/security/devices/" + r.id() + "/activate";
        String body = "{\"encProof\":\"" + secret + "\"}";
        long now = System.currentTimeMillis();

        // no envelope at all
        MockHttpServletResponse plain = mvc.perform(request(HttpMethod.POST, java.net.URI.create(url)).header("Authorization", "Bearer " + u.token()).contentType("application/json").content(body)).andReturn().getResponse();
        assertThat(plain.getStatus()).isEqualTo(400);
        assertThat(errorCode(plain)).isEqualTo("SEC_ENVELOPE_INVALID");
        // too old, too new
        assertThat(errorCode(mvc.perform(r.dev().sealed(url, body, u.token(), now - 200_000, UUID.randomUUID().toString(), null)).andReturn().getResponse())).isEqualTo("SEC_STALE");
        MockHttpServletResponse stale = mvc.perform(r.dev().sealed(url, body, u.token(), now + 200_000, UUID.randomUUID().toString(), null)).andReturn().getResponse();
        assertThat(stale.getStatus()).isEqualTo(401);
        assertThat(json.readTree(stale.getContentAsString()).at("/error/data/serverTime").asText()).matches("\\d{13}");
        // a changed body breaks the signature: SEC_SIGNATURE_INVALID, and (TM-1) no nonce is stored for a bad seal
        String nonce = Base64Url.encode(QmSecCrypto.randomBytes(16));
        var tampered = r.dev().sealed(url, body, u.token(), now, UUID.randomUUID().toString(), nonce).content("{\"encProof\":\"" + Base64Url.encode(QmSecCrypto.randomBytes(32)) + "\"}");
        MockHttpServletResponse bad = mvc.perform(tampered).andReturn().getResponse();
        assertThat(bad.getStatus()).isEqualTo(401);
        assertThat(errorCode(bad)).isEqualTo("SEC_SIGNATURE_INVALID");
        assertThat(count("select count(*) from api_nonces where key_id = ?", r.dev().sigKid)).isZero();
        // another person's token with the right seal: the key is not theirs
        assertThat(errorCode(mvc.perform(r.dev().sealedPost(url, body, other.token())).andReturn().getResponse())).isEqualTo("SEC_DEVICE_NOT_REGISTERED");
        // the ACTIVE key is required for rotation, a PENDING key is not enough
        assertThat(errorCode(mvc.perform(r.dev().sealedPost("/api/security/devices/" + r.id() + "/rotate", "{}", u.token())).andReturn().getResponse())).isEqualTo("SEC_DEVICE_NOT_REGISTERED");
        // the right call works once; byte-identical resend (same nonce) is a replay, checked after the signature
        var first = r.dev().sealed(url, body, u.token(), now, UUID.randomUUID().toString(), null);
        assertThat(mvc.perform(first).andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(count("select count(*) from api_nonces where key_id = ?", r.dev().sigKid)).isEqualTo(1);
    }

    @Test
    void aSealedCallWithAUsedNonceIsAReplay() throws Exception {
        Person u = registerUser();
        Reg r = register(u.token(), "Replay");
        String secret = r.dev().secretOf(r.answer().get("encProof").asText());
        String url = "/api/security/devices/" + r.id() + "/activate";
        String body = "{\"encProof\":\"" + Base64Url.encode(QmSecCrypto.randomBytes(32)) + "\"}";      // a wrong proof: counts a try but the nonce is stored
        String nonce = Base64Url.encode(QmSecCrypto.randomBytes(16));
        assertThat(errorCode(mvc.perform(r.dev().sealed(url, body, u.token(), System.currentTimeMillis(), UUID.randomUUID().toString(), nonce)).andReturn().getResponse())).isEqualTo("SEC_ACTIVATION_INVALID");
        MockHttpServletResponse again = mvc.perform(r.dev().sealed(url, "{\"encProof\":\"" + secret + "\"}", u.token(), System.currentTimeMillis(), UUID.randomUUID().toString(), nonce)).andReturn().getResponse();
        assertThat(again.getStatus()).isEqualTo(409);
        assertThat(errorCode(again)).isEqualTo("SEC_REPLAY");
        assertThat(status(r.id())).as("the replayed call did nothing").isEqualTo("PENDING");
    }

    @Test
    void aSecondRotationSupersedesAPendingOne() throws Exception {
        Person u = registerUser();
        Reg r = registerAndActivate(u.token(), "Rotating");
        List<DeviceTestSupport.Dev> sets = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            JsonNode c = challenge(u.token(), "ROTATE", 201);
            DeviceTestSupport.Dev next = new DeviceTestSupport.Dev();
            sets.add(next);
            String rotateBody = json.writeValueAsString(next.registration("ROTATE", c.get("challengeId").asText(), c.get("challenge").asText(), r.id(), "x"));
            assertThat(mvc.perform(r.dev().sealedPost("/api/security/devices/" + r.id() + "/rotate", rotateBody, u.token())).andReturn().getResponse().getStatus()).isEqualTo(201);
        }
        assertThat(jdbc.queryForObject("select status || ':' || revoked_by from client_public_keys where key_id = ?", String.class, sets.get(0).sigKid)).isEqualTo("REVOKED:SUPERSEDED");
        assertThat(jdbc.queryForObject("select status from client_public_keys where key_id = ?", String.class, sets.get(1).sigKid)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("select status from client_public_keys where key_id = ?", String.class, r.dev().sigKid)).isEqualTo("ACTIVE");
    }

    // ---------------------------------------------------------------- limits

    @Test
    void theDeviceLimitIs10AndAFreedSlotWorksAgain() throws Exception {
        Person u = registerUser();
        plant(u.id(), 10, "ACTIVE");
        JsonNode c = challenge(u.token(), "REGISTER", 201);
        DeviceTestSupport.Dev dev = new DeviceTestSupport.Dev();
        JsonNode err = post(u.token(), "/api/security/devices", dev.registration("REGISTER", c.get("challengeId").asText(), c.get("challenge").asText(), null, "Eleventh"), 409);
        assertThat(code(err)).isEqualTo("SEC_DEVICE_LIMIT");
        assertThat(err.at("/error/data/limit").asText()).isEqualTo("10");
        assertThat(err.at("/error/data/active").asText()).isEqualTo("10");
        // the owner frees a slot from the list and registers
        JsonNode list = get(u.token(), "/api/security/devices?limit=1", 200);
        delete(u.token(), "/api/security/devices/" + list.at("/items/0/deviceId").asText(), 204);
        JsonNode c2 = challenge(u.token(), "REGISTER", 201);
        post(u.token(), "/api/security/devices", dev.registration("REGISTER", c2.get("challengeId").asText(), c2.get("challenge").asText(), null, "Eleventh"), 201);
        // the admin lowers the limit (admin setting 1 to 20)
        put(adminToken, "/api/admin/platform-settings", Map.of("securityDeviceLimit", 2), 200);
        try {
            Person v = registerUser();
            plant(v.id(), 2, "ACTIVE");
            JsonNode c3 = challenge(v.token(), "REGISTER", 201);
            JsonNode e = post(v.token(), "/api/security/devices", new DeviceTestSupport.Dev().registration("REGISTER", c3.get("challengeId").asText(), c3.get("challenge").asText(), null, "Third"), 409);
            assertThat(e.at("/error/data/limit").asText()).isEqualTo("2");
        } finally {
            put(adminToken, "/api/admin/platform-settings", Map.of("securityDeviceLimit", 10), 200);
        }
    }

    @Test
    void registrationsAreLimitedTo5PerHour() throws Exception {
        Person u = registerUser();
        for (int i = 0; i < 5; i++) {      // five consumed challenges in the last hour
            jdbc.update("insert into security_challenges (id, user_id, purpose, challenge_hash, created_at, expires_at, used_at) values (?, ?, 'REGISTER', ?, now(), now() + interval '5 minutes', now())",
                    UUID.randomUUID(), u.id(), new byte[32]);
        }
        JsonNode c = challenge(u.token(), "REGISTER", 201);
        MockHttpServletResponse res = mvc.perform(request(HttpMethod.POST, java.net.URI.create("/api/security/devices")).header("Authorization", "Bearer " + u.token()).contentType("application/json")
                .content(json.writeValueAsString(new DeviceTestSupport.Dev().registration("REGISTER", c.get("challengeId").asText(), c.get("challenge").asText(), null, "x")))).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(errorCode(res)).isEqualTo("SEC_RATE_LIMITED");
        assertThat(res.getHeader("Retry-After")).isNotBlank();
    }

    // ---------------------------------------------------------------- listing

    @Test
    void theListIsCursorPagedNewestFirstAndFilteredByStatus() throws Exception {
        Person u = registerUser();
        plant(u.id(), 6, "ACTIVE");
        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            JsonNode page = get(u.token(), "/api/security/devices?limit=2" + (cursor == null ? "" : "&cursor=" + cursor), 200);
            page.get("items").forEach(i -> seen.add(i.get("deviceId").asText()));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asText();
            pages++;
        } while (cursor != null);
        assertThat(pages).isEqualTo(3);
        assertThat(seen).hasSize(6).doesNotHaveDuplicates();
        List<String> created = jdbc.queryForList("select id::text from client_devices where user_id = ? order by created_at desc, id desc", String.class, u.id());
        assertThat(seen).isEqualTo(created);
        assertThat(get(u.token(), "/api/security/devices?status=PENDING", 200).get("items")).isEmpty();
        assertThat(get(u.token(), "/api/security/devices?limit=50", 200).get("items")).hasSize(6);
        assertThat(code(get(u.token(), "/api/security/devices?status=NOPE", 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(get(u.token(), "/api/security/devices?cursor=!!!", 400))).isEqualTo("VALIDATION_FAILED");
        get(u.token(), "/api/security/devices?limit=51", 400);
        // somebody else's devices never show up
        assertThat(get(registerUser().token(), "/api/security/devices", 200).get("items")).isEmpty();
    }

    // ---------------------------------------------------------------- revoking

    @Test
    void signOutRevokesAsLogoutAndAForeignDeviceIsNotFound() throws Exception {
        Person u = registerUser(), other = registerUser();
        Reg r = registerAndActivate(u.token(), "Sign-out");
        delete(other.token(), "/api/security/devices/" + r.id(), 404);
        assertThat(status(r.id())).isEqualTo("ACTIVE");
        delete(u.token(), "/api/security/devices/" + r.id() + "?reason=logout", 204);
        assertThat(jdbc.queryForObject("select revoked_by from client_public_keys where device_id = ?::uuid and key_type = 'SIG'", String.class, r.id())).isEqualTo("LOGOUT");
        delete(u.token(), "/api/security/devices/not-a-uuid", 404);
    }

    @Test
    void anAdminSeesAndRevokesAnyPersonsDevices() throws Exception {
        Person u = registerUser();
        Reg r = registerAndActivate(u.token(), "Admin view");
        JsonNode list = get(adminToken, "/api/admin/security/devices?userId=" + u.id(), 200);
        assertThat(list.get("items")).hasSize(1);
        assertThat(list.at("/items/0/userId").asLong()).isEqualTo(u.id());
        assertThat(list.at("/items/0/username").asText()).isEqualTo(u.username());
        assertThat(get(adminToken, "/api/admin/security/devices?userId=" + u.id() + "&status=REVOKED", 200).get("items")).isEmpty();
        get(adminToken, "/api/admin/security/devices?limit=1", 200);
        get(u.token(), "/api/admin/security/devices", 403);
        delete(u.token(), "/api/admin/security/devices/" + r.id(), 403);
        delete(adminToken, "/api/admin/security/devices/" + r.id(), 204);
        assertThat(jdbc.queryForObject("select revoked_by from client_public_keys where device_id = ?::uuid and key_type = 'SIG'", String.class, r.id())).isEqualTo("ADMIN");
        long adminId = jdbc.queryForObject("select actor_user_id from security_audit_log where device_id = ?::uuid and event = 'DEVICE_REVOKED' order by id desc limit 1", Long.class, r.id());
        assertThat(adminId).isNotEqualTo(u.id());
        delete(adminToken, "/api/admin/security/devices/" + UUID.randomUUID(), 404);
    }

    @Test
    void aPasswordChangeRevokesEveryDeviceInTheSameTransaction() throws Exception {
        Person u = registerUser();
        Reg a = registerAndActivate(u.token(), "One"), pending = register(u.token(), "Two");
        post(u.token(), "/api/me/password", Map.of("currentPassword", PW, "newPassword", PW + "x"), 204);
        for (String id : List.of(a.id(), pending.id())) {
            assertThat(jdbc.queryForObject("select count(distinct revoked_by) || ':' || min(revoked_by) from client_public_keys where device_id = ?::uuid", String.class, id)).isEqualTo("1:SYSTEM_PASSWORD_CHANGE");
        }
        assertThat(count("select count(*) from security_audit_log where user_id = ? and event = 'DEVICE_REVOKED' and reason = 'SYSTEM_PASSWORD_CHANGE'", u.id())).isEqualTo(2);
    }

    @Test
    void aPasswordResetAndASuspensionRevokeToo() throws Exception {
        Person u = registerUser(), v = registerUser();
        Reg a = registerAndActivate(u.token(), "Reset"), b = registerAndActivate(v.token(), "Suspend");
        post(adminToken, "/api/admin/users/" + v.id() + "/suspend", null, 200);
        assertThat(jdbc.queryForObject("select revoked_by from client_public_keys where device_id = ?::uuid and key_type = 'SIG'", String.class, b.id())).isEqualTo("SYSTEM_ACCOUNT_DISABLED");
        // reset by the one-time link
        String link = tokens.issue(u.id(), com.project.quizmasterbackend.models.AuthTokenPurpose.PASSWORD_RESET, "127.0.0.1");
        post(null, "/api/auth/reset-password", Map.of("token", link, "newPassword", PW + "y"), 200);
        assertThat(jdbc.queryForObject("select revoked_by from client_public_keys where device_id = ?::uuid and key_type = 'SIG'", String.class, a.id())).isEqualTo("SYSTEM_PASSWORD_CHANGE");
    }

    // ---------------------------------------------------------------- clean-up

    @Test
    void theCleanUpExpiresKeySetsAndRemovesOldRows() throws Exception {
        Person u = registerUser();
        Reg pending = register(u.token(), "Never activated");
        Reg active = registerAndActivate(u.token(), "Old key");
        Reg retiring = registerAndActivate(u.token(), "Retiring");
        jdbc.update("update client_public_keys set status = 'RETIRING', expires_at = now() - interval '1 minute' where device_id = ?::uuid", retiring.id());
        jdbc.update("update client_public_keys set expires_at = now() - interval '1 minute' where device_id = ?::uuid", pending.id());
        jdbc.update("update client_public_keys set expires_at = now() - interval '1 minute' where device_id = ?::uuid", active.id());
        byte[] hash = ("old-" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        jdbc.update("insert into api_nonces (nonce_hash, key_id, expires_at) values (?, 'x', now() - interval '1 hour')", hash);
        jdbc.update("insert into security_challenges (id, user_id, purpose, challenge_hash, created_at, expires_at) values (?, ?, 'REGISTER', ?, now() - interval '3 hours', now() - interval '3 hours')",
                UUID.randomUUID(), u.id(), new byte[32]);
        DeviceService.Cleanup done = devices.maintain(Instant.now());
        assertThat(done.pendingExpired()).isGreaterThanOrEqualTo(1);
        assertThat(done.activeExpired()).isGreaterThanOrEqualTo(1);
        assertThat(done.retiringExpired()).isGreaterThanOrEqualTo(1);
        assertThat(done.nonces()).isGreaterThanOrEqualTo(1);
        assertThat(status(pending.id())).isEqualTo("EXPIRED");
        assertThat(status(active.id())).isEqualTo("EXPIRED");
        assertThat(status(retiring.id())).isEqualTo("EXPIRED");
        assertThat(count("select count(*) from api_nonces where nonce_hash = ?", hash)).isZero();
        assertThat(count("select count(*) from security_challenges where user_id = ? and created_at < now() - interval '2 hours'", u.id())).isZero();
        assertThat(count("select count(*) from security_audit_log where device_id = ?::uuid and event = 'DEVICE_EXPIRED'", pending.id())).isEqualTo(1);
        assertThat(count("select count(*) from security_activation where device_id = ?::uuid", pending.id())).isZero();
        // an expired set cannot seal
        assertThat(get(u.token(), "/api/security/devices?status=EXPIRED", 200).get("items").size()).isGreaterThanOrEqualTo(3);
    }

    // ---------------------------------------------------------------- the published key set

    @Test
    void theKeySetCarriesThePolicyTableWhileOn() throws Exception {
        JsonNode set = get(null, "/api/security/keys", 200);
        assertThat(set.get("policy").size()).isGreaterThan(60);
        assertThat(set.at("/policy/0/m").asText()).isEqualTo("*");
        boolean autosave = false;
        for (JsonNode e : set.get("policy")) {
            if (e.get("p").asText().equals("/api/attempts/*/answers/*")) {
                autosave = true;
                assertThat(e.get("req").asText()).isEqualTo("ENCRYPT_SIGN");
            }
            if (e.get("p").asText().startsWith("/api/org/questions/")) assertThat(e.get("res").asText()).isEqualTo("NONE");
        }
        assertThat(autosave).isTrue();
        // the new-device mail template is listed (and editable) while the layer is on
        assertThat(get(adminToken, "/api/admin/email-templates", 200).toString()).contains("device-new");
        assertThat(get(adminToken, "/api/admin/email-templates/device-new", 200).toString()).contains("deviceLabel");
    }
}
