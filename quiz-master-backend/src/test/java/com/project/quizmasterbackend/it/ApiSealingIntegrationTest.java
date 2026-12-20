package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.apisec.Base64Url;
import com.project.quizmasterbackend.apisec.ClientKeyCache;
import com.project.quizmasterbackend.apisec.DeviceService;
import com.project.quizmasterbackend.apisec.IdempotencyStore;
import com.project.quizmasterbackend.apisec.QmSecCrypto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phases 16.6 to 16.8 with the server switch ON and BOTH groups enforced (TEST ONLY server keys): the request side (envelope, window, device keys,
 * signature before nonce, replay, decryption, downgrade), the response side (sealed and locked answers, errors, files, uploads) and idempotency, end to
 * end through MockMvc with a Java client that holds a real activated device. Threat-model cases are named in the comments (TC-nn).
 */
@Import(SealTestController.class)
class ApiSealingIntegrationTest extends SealingTestBase {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) throws IOException {
        securityProps(registry, "security.api.mode.group2", "enforce");
    }

    @Autowired ClientKeyCache keyCache;

    // ================================================================ round trips (TC-26)

    @Test
    void aSignOnlyRoundTripIsVerifiedAndTheControllerSeesAPlainRequest() throws Exception {
        SealClient.Spec s = spec(HttpMethod.POST, "/api/reports/qmtest/sign?q=Jos%C3%A9%20Kumar&b=1").json("{\"hello\":\"world\"}");
        SealClient.Opened o = call(client, s);
        assertThat(o.status()).isEqualTo(200);
        assertThat(o.signed()).isTrue();
        assertThat(o.verified()).isTrue();
        assertThat(o.encrypted()).isFalse();                             // group 2 route: sign only
        assertThat(o.json().at("/echo/hello").asText()).isEqualTo("world");
        assertThat(o.json().get("q").asText()).isEqualTo("José Kumar");
        assertThat(o.raw().getHeader("QM-Sec-Version")).isEqualTo("qm-sec/1");
        assertThat(o.raw().getHeader("QM-Sec-Alg")).isEqualTo("-|-|PS256");
        assertThat(o.raw().getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    void anEncryptedRoundTripLocksBothDirections() throws Exception {
        MockHttpServletResponse res = raw(client, autosave("{\"answer\":\"B\",\"secret\":\"plain-marker-123\"}"));
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getHeader("QM-Sec-Alg")).isEqualTo("A256GCM|RSA-OAEP-256|PS256");
        assertThat(res.getContentType()).startsWith("application/qm-sec");
        assertThat(res.getContentAsString(StandardCharsets.ISO_8859_1)).doesNotContain("plain-marker-123").doesNotContain("echo");
        SealClient.Opened o = call(client, autosave("{\"answer\":\"B\",\"secret\":\"plain-marker-123\"}"));
        assertThat(o.verified()).isTrue();
        assertThat(o.encrypted()).isTrue();
        assertThat(o.json().at("/echo/secret").asText()).isEqualTo("plain-marker-123");
        assertThat(o.json().get("q").asText()).isEqualTo("7");
        assertThat(o.contentType()).startsWith("application/json");
    }

    @Test
    void aGetWithASignedRequestGetsALockedAnswer() throws Exception {
        SealClient.Opened o = call(client, spec(HttpMethod.GET, "/api/attempts/qmtest"));
        assertThat(o.verified()).isTrue();
        assertThat(o.encrypted()).isTrue();
        assertThat(o.json().get("attempt").asText()).isEqualTo("secret-payload");
        SealClient.Opened me = call(client, spec(HttpMethod.GET, "/api/me"));         // the real account route
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.encrypted()).isTrue();
        assertThat(me.text()).contains(alice.username());
    }

    @Test
    void errorsAfterTheFilterKeepTheApiErrorShapeAndAreLocked() throws Exception {                 // TC-26
        SealClient.Spec s = spec(HttpMethod.POST, "/api/attempts/qmtest/submit?status=409").json("{}");
        s.encrypt = true;
        SealClient.Opened o = call(client, s);
        assertThat(o.status()).isEqualTo(409);
        assertThat(o.verified()).isTrue();
        assertThat(o.encrypted()).isTrue();
        assertThat(o.code()).isEqualTo("BOOM");
        SealClient.Opened denied = call(client, spec(HttpMethod.GET, "/api/admin/emails"));   // a role check after the filter (a student on an admin route)
        assertThat(denied.status()).isEqualTo(403);
        assertThat(denied.verified()).isTrue();
        assertThat(denied.encrypted()).isTrue();
        assertThat(denied.code()).isEqualTo("FORBIDDEN");
    }

    @Test
    void filesAreNotSealedButTheRequestIsStillChecked() throws Exception {                          // spec 4.6, policy row 16
        MockHttpServletResponse ok = raw(client, spec(HttpMethod.GET, "/api/attempts/qmtest/result-card.pdf"));
        assertThat(ok.getStatus()).isEqualTo(200);
        assertThat(ok.getContentType()).isEqualTo("application/pdf");
        assertThat(new String(ok.getContentAsByteArray(), StandardCharsets.ISO_8859_1)).startsWith("%PDF-1.4");
        assertThat(ok.getHeaderNames()).noneMatch(n -> n.toLowerCase().startsWith("qm-sec-"));
        assertThat(ok.getHeader("Content-Disposition")).contains("card.pdf");
        SealClient.Spec bad = spec(HttpMethod.GET, "/api/attempts/qmtest/result-card.pdf");
        bad.headerTamper = h -> h.put("QM-Sec-Rid", QmSecCrypto.newUuid());
        assertThat(call(client, bad).status()).isEqualTo(401);                                       // a download still needs a good seal
        SealClient.Spec plain = spec(HttpMethod.GET, "/api/attempts/qmtest/result-card.pdf");
        plain.noEnvelope = true;
        assertThat(raw(client, plain).getStatus()).isEqualTo(428);                                   // and the group is enforced
    }

    private byte[] multipartBody(String boundary, byte[] file, String note) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"note\"\r\n\r\n" + note + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"pic.bin\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(file);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    @Test
    void aSealedMultipartUploadReachesTheControllerAsAnOrdinaryUpload() throws Exception {
        byte[] file = new byte[3000];
        for (int i = 0; i < file.length; i++) file[i] = (byte) (i * 31);
        for (boolean encrypt : new boolean[]{false, true}) {
            SealClient.Spec s = spec(HttpMethod.POST, "/api/reports/qmtest/upload");
            s.body = multipartBody("----qmtestboundary7", file, "hello note");
            s.contentType = "multipart/form-data; boundary=----qmtestboundary7";
            s.encrypt = encrypt;
            SealClient.Opened o = call(client, s);
            assertThat(o.status()).as("encrypt=%s %s", encrypt, o.text()).isEqualTo(200);
            assertThat(o.verified()).isTrue();
            assertThat(o.json().get("name").asText()).isEqualTo("pic.bin");
            assertThat(o.json().get("size").asInt()).isEqualTo(3000);
            assertThat(o.json().get("note").asText()).isEqualTo("hello note");
            assertThat(o.json().get("sum").asInt()).isEqualTo(Arrays.hashCode(file));
        }
    }

    @Test
    void theRealProfilePhotoUploadWorksSealed() throws Exception {
        String boundary = "----photo9";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"me.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(smallPng());
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        SealClient.Spec s = spec(HttpMethod.PUT, "/api/me/photo");
        s.body = out.toByteArray();
        s.contentType = "multipart/form-data; boundary=" + boundary;
        SealClient.Opened o = call(client, s);
        assertThat(o.status()).as(o.text()).isEqualTo(200);
        assertThat(o.verified()).isTrue();
    }

    // ================================================================ attacks (TC-01 to TC-05, TC-14, TC-15)

    @Test
    void aTamperedBodyHeaderPathOrQueryIsRefusedAndStoresNoNonce() throws Exception {            // TC-04, TC-05, TC-15
        int before = nonceRows();
        SealClient.Spec body = autosave("{\"a\":1}");
        body.bodyTamper = b -> b[0][b[0].length / 2] ^= 1;
        assertThat(call(client, body).code()).isEqualTo("SEC_SIGNATURE_INVALID");
        SealClient.Spec swapped = spec(HttpMethod.POST, "/api/reports/qmtest/sign?x=1").json("{\"a\":1}");
        swapped.bodyTamper = b -> b[0] = "{\"a\":2}".getBytes(StandardCharsets.UTF_8);
        assertThat(call(client, swapped).code()).isEqualTo("SEC_SIGNATURE_INVALID");
        SealClient.Spec rid = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        rid.headerTamper = h -> h.put("QM-Sec-Rid", QmSecCrypto.newUuid());
        assertThat(call(client, rid).code()).isEqualTo("SEC_SIGNATURE_INVALID");
        SealClient.Spec path = autosave("{\"a\":1}");                           // signed for answer 8, sent to answer 7
        path.signedPath = "/api/attempts/qmtest/answers/8";
        assertThat(call(client, path).code()).isEqualTo("SEC_SIGNATURE_INVALID");
        SealClient.Spec query = spec(HttpMethod.POST, "/api/reports/qmtest/sign?q=a").json("{}");
        query.signedQuery = "q=b";
        assertThat(call(client, query).code()).isEqualTo("SEC_SIGNATURE_INVALID");
        SealClient.Spec ts = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        ts.headerTamper = h -> h.put("QM-Sec-Ts", Long.toString(System.currentTimeMillis() + 5));
        assertThat(call(client, ts).code()).isEqualTo("SEC_SIGNATURE_INVALID");
        SealClient.Spec ctype = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        ctype.headerTamper = h -> h.put("QM-Sec-Cekid", "-");
        assertThat(call(client, ctype).code()).isEqualTo("SEC_SIGNATURE_INVALID");
        assertThat(nonceRows()).isEqualTo(before);                              // TM-1: nothing was stored for any forged seal
    }

    @Test
    void aSealedCallCannotBeMovedToAnotherMethod() throws Exception {                            // TC-05
        SealClient.Spec s = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        SealClient.Call c = client.build(s);
        org.springframework.mock.web.MockHttpServletRequest signed = c.builder().buildRequest(new org.springframework.mock.web.MockServletContext());
        org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder moved = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .request(HttpMethod.PUT, "/api/reports/qmtest/sign").content("{}".getBytes(StandardCharsets.UTF_8)).contentType("application/json")
                .header("Authorization", "Bearer " + alice.token());
        for (String n : Collections.list(signed.getHeaderNames())) if (n.toLowerCase().startsWith("qm-sec-")) moved.header(n, signed.getHeader(n));
        MockHttpServletResponse res = mvc.perform(moved).andReturn().getResponse();
        assertThat(client.open(res, new SealClient.Sent("PUT", c.sent().path(), c.sent().query(), c.sent().ckid(), c.sent().cekid(), c.sent().rid())).code())
                .isEqualTo("SEC_SIGNATURE_INVALID");
    }

    @Test
    void sendingTheSameRequestTwiceIsAReplay() throws Exception {                                // TC-01, TC-03
        SealClient.Spec s = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{\"n\":1}");
        s.nonce = Base64Url.encode(QmSecCrypto.randomBytes(16));
        SealClient.Call first = client.build(s);
        assertThat(mvc.perform(first.builder()).andReturn().getResponse().getStatus()).isEqualTo(200);
        SealClient.Opened o = client.open(mvc.perform(first.builder()).andReturn().getResponse(), first.sent());     // byte-identical resend
        assertThat(o.status()).isEqualTo(409);
        assertThat(o.code()).isEqualTo("SEC_REPLAY");
        assertThat(o.verified()).isTrue();
        SealClient.Spec other = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{\"n\":2}");                   // TC-03: same nonce, new body, new valid signature
        other.nonce = s.nonce;
        assertThat(call(client, other).code()).isEqualTo("SEC_REPLAY");
    }

    @Test
    void anOldOrFutureTimestampIsStaleAndTellsTheServerTime() throws Exception {                 // TC-02, TC-17
        for (long skew : new long[]{-121_000, 121_000}) {
            SealClient.Spec s = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
            s.ts = System.currentTimeMillis() + skew;
            SealClient.Opened o = call(client, s);
            assertThat(o.status()).isEqualTo(401);
            assertThat(o.code()).isEqualTo("SEC_STALE");
            assertThat(o.json().at("/error/data/serverTime").asLong()).isBetween(System.currentTimeMillis() - 5000, System.currentTimeMillis() + 5000);
        }
        SealClient.Spec edge = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        edge.ts = System.currentTimeMillis() - 100_000;
        assertThat(call(client, edge).status()).isEqualTo(200);
    }

    @Test
    void aDeviceKeyOfAnotherPersonOrAnUnknownOneIsNotRegistered() throws Exception {              // TC-09, TC-08
        Person bob = registerUser();
        SealClient bobClient = enroll(bob);
        SealClient.Spec s = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");          // bob's token with alice's device key
        s.token = bob.token();
        SealClient.Opened foreign = call(client, s);
        assertThat(foreign.status()).isEqualTo(403);
        assertThat(foreign.code()).isEqualTo("SEC_DEVICE_NOT_REGISTERED");
        SealClient.Spec enc = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");        // an encryption key id where a signing key is required
        enc.ckid = client.dev.encKid;
        assertThat(call(client, enc).status()).isIn(400, 403);
        SealClient.Spec otherEnc = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");   // somebody else's encryption key as the answer key
        otherEnc.cekid = bobClient.dev.encKid;
        assertThat(call(client, otherEnc).code()).isEqualTo("SEC_DEVICE_NOT_REGISTERED");
        SealClient.Spec unknown = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        unknown.ckid = "dev-sig-AAAAAAAAAAAAAAAAAAAAAA";
        assertThat(call(client, unknown).code()).isEqualTo("SEC_DEVICE_NOT_REGISTERED");
    }

    @Test
    void aRevokedKeyStopsWorkingAtOnceHereAndWithinTheCacheTimeElsewhere() throws Exception {    // TC-10, TC-11, TM-3
        Person carol = registerUser();
        SealClient c = enroll(carol);
        assertThat(call(c, spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}")).status()).isEqualTo(200);   // cached now
        jdbc.update("update client_public_keys set status = 'REVOKED', revoked_at = now(), revoked_by = 'ADMIN' where key_id = ?", c.dev.sigKid);   // "another instance"
        long start = System.currentTimeMillis();
        int status;
        do {
            status = call(c, spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}")).status();
            if (status == 200) Thread.sleep(250);
        } while (status == 200 && System.currentTimeMillis() - start < 6000);
        assertThat(status).isEqualTo(403);
        assertThat(System.currentTimeMillis() - start).isLessThanOrEqualTo(3500);                  // cache time 2 s plus a little
        Person dave = registerUser();                                                              // a revoke through this instance is immediate
        SealClient d = enroll(dave);
        assertThat(call(d, spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}")).status()).isEqualTo(200);
        String deviceId = jdbc.queryForObject("select device_id::text from client_public_keys where key_id = ?", String.class, d.dev.sigKid);
        devices.revokeOwn(dave.id(), deviceId, false);
        assertThat(call(d, spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}")).code()).isEqualTo("SEC_DEVICE_NOT_REGISTERED");
    }

    @Test
    void anExpiredKeyIsRefusedEvenBeforeTheCleanUpJobRuns() throws Exception {                    // TC-10
        Person erin = registerUser();
        SealClient e = enroll(erin);
        jdbc.update("update client_public_keys set expires_at = now() - interval '1 minute' where key_id = ?", e.dev.sigKid);
        keyCache.clear();
        assertThat(call(e, spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}")).code()).isEqualTo("SEC_DEVICE_NOT_REGISTERED");
    }

    @Test
    void everyDecryptionFailureIsTheSameSingleCode() throws Exception {                            // TC-14
        List<String> codes = new ArrayList<>();
        SealClient.Spec badTag = autosave("{\"a\":1}");
        badTag.corruptCiphertextBeforeSigning = new byte[40];                                      // signed, but not valid ciphertext
        codes.add(call(client, badTag).code());
        SealClient.Spec shortBody = autosave("{\"a\":1}");
        shortBody.corruptCiphertextBeforeSigning = new byte[3];
        codes.add(call(client, shortBody).code());
        SealClient.Spec badWrap = autosave("{\"a\":1}");
        badWrap.keyTamperBeforeSigning = k -> k[0] = QmSecCrypto.randomBytes(384);                  // not an OAEP block
        codes.add(call(client, badWrap).code());
        SealClient.Spec wrongLen = autosave("{\"a\":1}");
        wrongLen.keyTamperBeforeSigning = k -> k[0] = QmSecCrypto.oaepWrap(client.serverEnc, QmSecCrypto.randomBytes(16));   // a 16-byte key
        codes.add(call(client, wrongLen).code());
        assertThat(codes).containsOnly("SEC_DECRYPT_FAILED");
        SealClient.Spec again = autosave("{\"a\":1}");
        again.corruptCiphertextBeforeSigning = new byte[40];
        SealClient.Opened o = call(client, again);
        assertThat(o.status()).isEqualTo(400);
        assertThat(o.text()).doesNotContainIgnoringCase("padding").doesNotContainIgnoringCase("tag");
    }

    @Test
    void envelopeMistakesAreRefusedWithOneCode() throws Exception {                              // TC-08
        SealClient.Spec alg = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        alg.headerTamper = h -> h.put("QM-Sec-Alg", "A128GCM|RSA-OAEP|PS256");
        assertThat(call(client, alg).code()).isEqualTo("SEC_ENVELOPE_INVALID");
        SealClient.Spec ver = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        ver.headerTamper = h -> h.put("QM-Sec-Version", "qm-sec/2");
        assertThat(call(client, ver).code()).isEqualTo("SEC_VERSION_UNSUPPORTED");
        SealClient.Spec ctype = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        ctype.contentType = "text/plain";
        assertThat(call(client, ctype).code()).isEqualTo("SEC_ENVELOPE_INVALID");
        SealClient.Spec space = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        space.headerTamper = h -> h.put("QM-Sec-Nonce", h.get("QM-Sec-Nonce") + " ");
        assertThat(call(client, space).code()).isEqualTo("SEC_ENVELOPE_INVALID");
    }

    @Test
    void anUnknownServerKeyIdAsksTheClientToRotate() throws Exception {                          // TC-21
        SealClient.Spec s = autosave("{}");
        s.kid = "srv-enc-2026-01-09";
        SealClient.Opened o = call(client, s);
        assertThat(o.status()).isEqualTo(426);
        assertThat(o.code()).isEqualTo("SEC_KEY_ROTATE");
        assertThat(o.json().at("/error/data/currentKid").asText()).isEqualTo(SealClient.SERVER_ENC_KID);
        assertThat(o.raw().getHeader("Upgrade")).isEqualTo("qm-sec/1");
    }

    @Test
    void aBodyOverTheLimitIsRefusedBeforeAnyRsaWork() throws Exception {
        SealClient.Spec big = spec(HttpMethod.POST, "/api/reports/qmtest/sign");
        big.body = new byte[1024 * 1024 + 1];
        Arrays.fill(big.body, (byte) ' ');
        SealClient.Opened o = call(client, big);
        assertThat(o.status()).isEqualTo(413);
        assertThat(o.code()).isEqualTo("SEC_BODY_TOO_LARGE");
        assertThat(o.signed()).isTrue();
    }

    // ================================================================ downgrade (TC-06)

    @Test
    void groupOneRefusesAnythingLessThanTheFullSeal() throws Exception {                        // TC-06, DG-1 to DG-3
        SealClient.Spec none = autosave("{\"a\":1}");
        none.noEnvelope = true;
        SealClient.Opened a = call(client, none);
        assertThat(a.status()).isEqualTo(428);
        assertThat(a.code()).isEqualTo("SEC_REQUIRED");
        assertThat(a.signed()).isTrue();
        SealClient.Spec signOnly = autosave("{\"a\":1}");                                         // DG-2: a body sent sign-only
        signOnly.encrypt = false;
        assertThat(call(client, signOnly).status()).isEqualTo(428);
        SealClient.Spec noAnswerKey = autosave("{\"a\":1}");                                      // DG-3: no key to lock the answer to
        noAnswerKey.cekid = "-";
        assertThat(call(client, noAnswerKey).status()).isEqualTo(428);
        SealClient.Spec getNoKey = spec(HttpMethod.GET, "/api/attempts/qmtest");
        getNoKey.cekid = "-";
        assertThat(call(client, getNoKey).status()).isEqualTo(428);
        SealClient.Spec groupTwo = spec(HttpMethod.GET, "/api/reports/qmtest/plain");
        groupTwo.noEnvelope = true;                                                               // group 2 is enforced in this class too
        assertThat(raw(client, groupTwo).getStatus()).isEqualTo(428);
    }

    @Test
    void theAutosaveFallbackIsOffUnlessTheServerConfigurationTurnsItOn() throws Exception {      // Q4
        SealClient.Spec signOnly = autosave("{\"a\":1}");
        signOnly.encrypt = false;
        assertThat(call(client, signOnly).status()).isEqualTo(428);
    }

    @Test
    void errorsBeforeTheFilterStayUnsignedAndPublicRoutesAreUntouched() throws Exception {      // spec 4.4
        SealClient.Spec badToken = spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}");
        badToken.token = "not-a-jwt";
        MockHttpServletResponse res = raw(client, badToken);
        assertThat(res.getStatus()).isEqualTo(401);
        assertThat(res.getHeader("QM-Sec-Sig")).isNull();
        MockHttpServletResponse pub = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/security/keys")).andReturn().getResponse();
        assertThat(pub.getStatus()).isEqualTo(200);
        assertThat(pub.getHeader("QM-Sec-Sig")).isNotNull();
        MockHttpServletResponse login = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/login").contentType("application/json")
                .content("{\"username\":\"nobody\",\"password\":\"x\"}")).andReturn().getResponse();
        assertThat(login.getStatus()).isEqualTo(401);
        assertThat(login.getHeader("QM-Sec-Sig")).isNull();
    }

    @Test
    void tooManyRefusedCallsBlockThePersonForAWhile() throws Exception {                          // TC-12
        Person frank = registerUser();
        SealClient f = enroll(frank);
        for (int i = 0; i < 30; i++) {
            SealClient.Spec bad = autosave("{}");
            bad.bodyTamper = b -> b[0][0] ^= 1;
            call(f, bad);
        }
        SealClient.Opened o = call(f, spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}"));
        assertThat(o.status()).isEqualTo(429);
        assertThat(o.code()).isEqualTo("SEC_RATE_LIMITED");
        assertThat(Integer.parseInt(o.raw().getHeader("Retry-After"))).isBetween(1, 300);
        assertThat(call(client, spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}")).status()).isEqualTo(200);   // another person is not affected
    }

    @Test
    void theCleanUpJobRemovesOldNoncesOnly() throws Exception {
        call(client, spec(HttpMethod.POST, "/api/reports/qmtest/sign").json("{}"));
        jdbc.update("insert into api_nonces (nonce_hash, key_id, expires_at) values (?, 'old', now() - interval '1 hour')", (Object) QmSecCrypto.randomBytes(32));
        int fresh = count("select count(*) from api_nonces where expires_at > now()");
        DeviceService.Cleanup done = devices.maintain(Instant.now());
        assertThat(done.nonces()).isGreaterThanOrEqualTo(1);
        assertThat(count("select count(*) from api_nonces where key_id = 'old'")).isZero();
        assertThat(count("select count(*) from api_nonces where expires_at > now()")).isEqualTo(fresh);
    }

    // ================================================================ idempotency (TC-18, TC-19)

    private SealClient.Spec submit(String key, String body) {
        SealClient.Spec s = spec(HttpMethod.POST, "/api/attempts/qmtest/submit").json(body);
        s.encrypt = true;
        s.idempotencyKey = key;
        return s;
    }

    @Test
    void aRetriedSubmitWithTheSameKeyReturnsTheFirstOutcomeWithoutRunningAgain() throws Exception {
        String key = UUID.randomUUID().toString();
        SealClient.Opened first = call(client, submit(key, "{\"n\":1}"));
        assertThat(first.status()).isEqualTo(201);
        assertThat(first.json().get("run").asInt()).isEqualTo(1);
        SealClient.Opened retry = call(client, submit(key, "{\"n\":1}"));      // a retry needs a fresh envelope with the same key
        assertThat(retry.status()).isEqualTo(201);
        assertThat(retry.verified()).isTrue();
        assertThat(retry.encrypted()).isTrue();
        assertThat(retry.json().get("run").asInt()).isEqualTo(1);
        assertThat(retry.raw().getHeader("Idempotent-Replayed")).isEqualTo("true");
        assertThat(first.raw().getHeader("Idempotent-Replayed")).isNull();
        assertThat(retry.raw().getHeader("QM-Sec-Resp-Id")).isNotEqualTo(first.raw().getHeader("QM-Sec-Resp-Id"));   // re-sealed fresh
        assertThat(SealTestController.SUBMITS.get()).isEqualTo(1);
        assertThat(count("select count(*) from api_idempotency where user_id = ? and state = 'COMPLETED'", alice.id())).isGreaterThanOrEqualTo(1);
        assertThat(count("select count(*) from security_audit_log where event = 'SEALED_CALL' and ckid = ? and length(canonical_sha256) = 43", client.dev.sigKid)).isGreaterThanOrEqualTo(2);
    }

    @Test
    void theSameKeyForAnotherBodyOrQueryIsRefusedNeverReplayed() throws Exception {
        String key = UUID.randomUUID().toString();
        assertThat(call(client, submit(key, "{\"n\":1}")).status()).isEqualTo(201);
        SealClient.Opened body = call(client, submit(key, "{\"n\":2}"));
        assertThat(body.status()).isEqualTo(422);
        assertThat(body.code()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(body.encrypted()).isTrue();                                                    // "as route"
        SealClient.Spec query = submit(key, "{\"n\":1}");
        query.url = "/api/attempts/qmtest/submit?x=1";
        assertThat(call(client, query).code()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(SealTestController.SUBMITS.get()).isEqualTo(1);
        assertThat(call(client, submit("not-a-uuid", "{}")).code()).isEqualTo("IDEMPOTENCY_KEY_INVALID");
    }

    @Test
    void aKeyIsPerPersonAndAnotherPersonsKeyIsNew() throws Exception {
        String key = UUID.randomUUID().toString();
        SealClient g = enroll(registerUser());
        assertThat(call(client, submit(key, "{\"n\":1}")).json().get("run").asInt()).isEqualTo(1);
        assertThat(call(g, submit(key, "{\"n\":1}")).json().get("run").asInt()).isEqualTo(2);
    }

    @Test
    void aFreshInProgressKeyAnswers409AndAnOldOneIsTakenOver() throws Exception {
        String key = UUID.randomUUID().toString();
        byte[] hash = QmSecCrypto.sha256("{\"n\":1}".getBytes(StandardCharsets.UTF_8));
        jdbc.update("insert into api_idempotency (user_id, idem_key, method, path, query, body_sha256, state, created_at, expires_at) values (?, ?::uuid, 'POST', ?, '-', ?, 'IN_PROGRESS', now(), now() + interval '1 day')",
                alice.id(), key, "/api/attempts/qmtest/submit", hash);
        SealClient.Opened busy = call(client, submit(key, "{\"n\":1}"));
        assertThat(busy.status()).isEqualTo(409);
        assertThat(busy.code()).isEqualTo("IDEMPOTENCY_IN_PROGRESS");
        assertThat(busy.raw().getHeader("Retry-After")).isEqualTo("1");
        assertThat(SealTestController.SUBMITS.get()).isZero();
        jdbc.update("update api_idempotency set created_at = now() - interval '61 seconds' where idem_key = ?::uuid", key);
        SealClient.Opened took = call(client, submit(key, "{\"n\":1}"));
        assertThat(took.status()).isEqualTo(201);
        assertThat(took.json().get("run").asInt()).isEqualTo(1);
        assertThat(count("select count(*) from security_audit_log where event = 'IDEMPOTENCY_TAKEOVER' and user_id = ?", alice.id())).isEqualTo(1);
        assertThat(call(client, submit(key, "{\"n\":1}")).raw().getHeader("Idempotent-Replayed")).isEqualTo("true");
    }

    @Test
    void aFailedHandlerFreesTheKeyAndAFourHundredIsStored() throws Exception {
        String key = UUID.randomUUID().toString();
        SealClient.Spec failing = submit(key, "{\"n\":1}");
        failing.url = "/api/attempts/qmtest/submit?status=500";
        assertThat(call(client, failing).status()).isEqualTo(500);
        assertThat(count("select count(*) from api_idempotency where idem_key = ?::uuid", key)).isZero();
        String key2 = UUID.randomUUID().toString();
        SealClient.Spec refused = submit(key2, "{\"n\":1}");
        refused.url = "/api/attempts/qmtest/submit?status=409";
        assertThat(call(client, refused).status()).isEqualTo(409);
        assertThat(count("select count(*) from api_idempotency where idem_key = ?::uuid and state = 'COMPLETED' and response_status = 409", key2)).isEqualTo(1);
    }

    @Test
    void aStoredAnswerOverSixtyFourKiBKeepsOnlyTheStatus() {
        UUID key = UUID.randomUUID();
        IdempotencyStore store = new IdempotencyStore(jdbc, java.time.Clock.systemUTC());
        byte[] hash = new byte[32];
        assertThat(store.begin(alice.id(), key, "POST", "/p", "-", hash).kind()).isEqualTo(IdempotencyStore.Kind.PROCEED);
        store.complete(alice.id(), key, 201, "application/json", new byte[70_000]);
        IdempotencyStore.Decision replay = store.begin(alice.id(), key, "POST", "/p", "-", hash);
        assertThat(replay.kind()).isEqualTo(IdempotencyStore.Kind.REPLAY);
        assertThat(replay.status()).isEqualTo(201);
        assertThat(replay.body()).isNull();
        assertThat(store.purge(Instant.now().plusSeconds(25 * 3600))).isGreaterThanOrEqualTo(1);
    }

    @Test
    void theJsonOfAKeySetShowsTheSealedRoutesToTheBrowser() throws Exception {
        JsonNode keys = json.readTree(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/security/keys")).andReturn().getResponse().getContentAsString());
        assertThat(keys.get("enabled").asBoolean()).isTrue();
        assertThat(keys.get("policy").size()).isGreaterThan(30);
    }
}
