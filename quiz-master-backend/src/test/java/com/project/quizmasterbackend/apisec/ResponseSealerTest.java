package com.project.quizmasterbackend.apisec;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.interfaces.RSAPublicKey;
import java.util.List;
import java.util.Map;

import static com.project.quizmasterbackend.apisec.QmSecTestSupport.hex;
import static org.assertj.core.api.Assertions.assertThat;

/** Server responses (spec 4.3, 5.6, 7.1) built with the TEST ONLY keys; test vector S1 is reproduced byte for byte where it is deterministic. */
class ResponseSealerTest {

    static final JsonNode V = QmSecTestSupport.vectors();
    static ServerKeyProvider ring;
    static RSAPublicKey serverSign, clientEnc;

    @BeforeAll
    static void keys() {
        ring = new PemServerKeyProvider(List.of(QmSecTestSupport.serverKey("srv-enc-2026-12-01", KeyUse.ENC, "server-enc"),
                QmSecTestSupport.serverKey("srv-sign-2026-12-01", KeyUse.SIG, "server-sign")), java.time.Clock.fixed(java.time.Instant.parse("2026-12-20T10:00:00Z"), java.time.ZoneOffset.UTC));
        serverSign = QmSecTestSupport.publicKey("server-sign");
        clientEnc = QmSecTestSupport.publicKey("client-enc");
    }

    ResponseSealer sealer() {
        return new ResponseSealer(ring, () -> 1797760800164L);
    }

    ResponseSealer.Context s1Context() {
        JsonNode r1 = V.get("r1");
        return new ResponseSealer.Context("PUT", Canonicalizer.path(r1.get("rawPath").asText()), Canonicalizer.query(r1.get("rawQuery").asText()),
                V.get("cliSigKid").asText(), r1.get("rid").asText(), V.get("cliEncKid").asText(), clientEnc);
    }

    ResponseSealer.Entropy s1Entropy() {
        JsonNode s1 = V.get("s1");
        return new ResponseSealer.Entropy(Base64Url.decode(s1.get("aesKey").asText()), Base64Url.decode(s1.get("iv").asText()), s1.get("respId").asText(), s1.get("ts").asLong());
    }

    @Test
    void s1_theEncryptedSignedResponseIsReproducedAndEverythingVerifies() {
        JsonNode s1 = V.get("s1");
        byte[] plaintext = Base64Url.decode(s1.get("plaintext").asText());
        assertThat(new String(plaintext, StandardCharsets.UTF_8)).isEqualTo("{\"saved\":true,\"savedAt\":\"2026-12-20T10:00:00Z\"}");

        ResponseSealer.Sealed sealed = sealer().seal(s1Context(), 200, "application/json", plaintext, s1Entropy());

        assertThat(sealed.httpContentType()).isEqualTo("application/qm-sec");
        assertThat(hex(sealed.body())).as("ciphertext||tag is deterministic").isEqualTo(s1.get("ctHex").asText());
        Map<String, String> h = sealed.headers();
        assertThat(h).containsEntry("QM-Sec-Version", "qm-sec/1").containsEntry("QM-Sec-Alg", "A256GCM|RSA-OAEP-256|PS256")
                .containsEntry("QM-Sec-Kid", "srv-sign-2026-12-01").containsEntry("QM-Sec-Ckid", "dev-sig-pXugSGD-OB1b-2OdAc42Nw")
                .containsEntry("QM-Sec-Cekid", "dev-enc-luwEVDAYXUe4f02bWbVf_g").containsEntry("QM-Sec-Ts", "1797760800164")
                .containsEntry("QM-Sec-Resp-Id", "c4a7e2b9-1d3f-4a5b-9c6d-7e8f9a0b1c2d").containsEntry("QM-Sec-Rid", "3f1c2a4e-8b7d-4c3e-9a2b-1d2e3f405162")
                .containsEntry("QM-Sec-Content-Type", "application/json").containsEntry("QM-Sec-Iv", "sLGys7S1tre4ubq7");
        assertThat(h.get("QM-Sec-Ek")).hasSize(512);
        assertThat(h.get("QM-Sec-Sig")).hasSize(512);

        // the wrapped key (randomised) unwraps with the client's encryption key to the AES key of the vector
        assertThat(Base64Url.encode(QmSecCrypto.oaepUnwrap(QmSecTestSupport.privateKey("client-enc"), Base64Url.decode(h.get("QM-Sec-Ek"))))).isEqualTo(s1.get("aesKey").asText());

        // the canonical string rebuilt the way a client does it equals the vector, and the (randomised) signature verifies
        CanonicalString canonical = clientView(h, sealed.body(), 200);
        // line 15 (ek hash) is of the randomised OAEP wrap, so it differs from the vector's wrap; every other line is identical
        List<String> expected = new java.util.ArrayList<>(List.of(s1.get("canonical").asText().split("\n")));
        List<String> got = new java.util.ArrayList<>(canonical.lines());
        assertThat(got.get(14)).isEqualTo(QmSecCrypto.sha256B64(Base64Url.decode(h.get("QM-Sec-Ek"))));
        expected.remove(14);
        got.remove(14);
        assertThat(got).isEqualTo(expected);
        assertThat(canonical.aad()).as("the AAD (lines 1 to 14) does not depend on the wrap").isEqualTo(QmSecTestSupport.utf8(s1.get("aad").asText()));
        assertThat(QmSecCrypto.pssVerify(serverSign, canonical.bytes(), Base64Url.decode(h.get("QM-Sec-Sig")))).isTrue();

        // and the client can decrypt it with the AAD of lines 1 to 14
        byte[] aesKey = QmSecCrypto.oaepUnwrap(QmSecTestSupport.privateKey("client-enc"), Base64Url.decode(h.get("QM-Sec-Ek")));
        assertThat(QmSecCrypto.aesGcmDecrypt(aesKey, Base64Url.decode(h.get("QM-Sec-Iv")), canonical.aad(), sealed.body())).isEqualTo(plaintext);
    }

    /** What the browser does (spec 7.2): rebuild the response canonical string from its own remembered request and the response headers. */
    static CanonicalString clientView(Map<String, String> h, byte[] httpBody, int status) {
        JsonNode r1 = V.get("r1");
        String ct = h.get("QM-Sec-Content-Type");
        String ek = h.get("QM-Sec-Ek"), iv = h.get("QM-Sec-Iv");
        return CanonicalString.response(h.get("QM-Sec-Alg"), h.get("QM-Sec-Kid"), r1.get("ckid").asText(), "-".equals(h.get("QM-Sec-Cekid")) ? null : h.get("QM-Sec-Cekid"), "PUT",
                Canonicalizer.path(r1.get("rawPath").asText()), "-", h.get("QM-Sec-Ts"), h.get("QM-Sec-Resp-Id"), r1.get("rid").asText(), status, "-".equals(ct) ? null : ct,
                ek == null ? null : QmSecCrypto.sha256B64(Base64Url.decode(ek)), iv, QmSecCrypto.sha256B64(httpBody));
    }

    @Test
    void aSignOnlyResponseKeepsTheBodyAndHasNoWrapOrIv() {
        byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
        ResponseSealer.Context ctx = new ResponseSealer.Context("GET", "/api/me/exams", "-", "dev-sig-pXugSGD-OB1b-2OdAc42Nw", "9b2e4c1d-5a6f-4e7d-8c9b-0a1b2c3d4e5f", null, null);
        ResponseSealer.Sealed sealed = sealer().seal(ctx, 200, "application/json", body);
        assertThat(sealed.body()).isEqualTo(body);
        assertThat(sealed.httpContentType()).isEqualTo("application/json");
        assertThat(sealed.headers()).containsEntry("QM-Sec-Alg", "-|-|PS256").containsEntry("QM-Sec-Cekid", "-").doesNotContainKeys("QM-Sec-Ek", "QM-Sec-Iv");
        assertThat(sealed.headers().get("QM-Sec-Ts")).isEqualTo("1797760800164");
        assertThat(QmSec.isUuidV4(sealed.headers().get("QM-Sec-Resp-Id"))).isTrue();
        CanonicalString canonical = CanonicalString.response("-|-|PS256", "srv-sign-2026-12-01", "dev-sig-pXugSGD-OB1b-2OdAc42Nw", null, "GET", "/api/me/exams", "-",
                sealed.headers().get("QM-Sec-Ts"), sealed.headers().get("QM-Sec-Resp-Id"), "9b2e4c1d-5a6f-4e7d-8c9b-0a1b2c3d4e5f", 200, "application/json", null, null, QmSecCrypto.sha256B64(body));
        assertThat(QmSecCrypto.pssVerify(serverSign, canonical.bytes(), Base64Url.decode(sealed.headers().get("QM-Sec-Sig")))).isTrue();
    }

    @Test
    void anAnswerWithoutBodyOrEchoesUsesDashes() {
        ResponseSealer.Context ctx = new ResponseSealer.Context("GET", "/api/security/keys", "-", null, null, null, null);
        ResponseSealer.Sealed sealed = sealer().seal(ctx, 204, null, new byte[0]);
        assertThat(sealed.headers()).containsEntry("QM-Sec-Ckid", "-").containsEntry("QM-Sec-Rid", "-").containsEntry("QM-Sec-Content-Type", "-");
        assertThat(sealed.httpContentType()).isNull();
        assertThat(sealed.body()).isEmpty();
        CanonicalString canonical = CanonicalString.response("-|-|PS256", "srv-sign-2026-12-01", null, null, "GET", "/api/security/keys", "-", sealed.headers().get("QM-Sec-Ts"),
                sealed.headers().get("QM-Sec-Resp-Id"), null, 204, null, null, null, QmSec.EMPTY_BODY_HASH);
        assertThat(canonical.lines().get(12)).isEqualTo("204");
        assertThat(QmSecCrypto.pssVerify(serverSign, canonical.bytes(), Base64Url.decode(sealed.headers().get("QM-Sec-Sig")))).isTrue();
    }

    @Test
    void anErrorStatusIsPartOfTheSignedString() {
        ResponseSealer.Context ctx = new ResponseSealer.Context("GET", "/api/me", "-", null, null, null, null);
        byte[] body = "{\"error\":{\"code\":\"SEC_STALE\"}}".getBytes(StandardCharsets.UTF_8);
        ResponseSealer.Sealed sealed = sealer().seal(ctx, 401, "application/json", body);
        Map<String, String> h = sealed.headers();
        CanonicalString as401 = CanonicalString.response("-|-|PS256", "srv-sign-2026-12-01", null, null, "GET", "/api/me", "-", h.get("QM-Sec-Ts"), h.get("QM-Sec-Resp-Id"), null, 401,
                "application/json", null, null, QmSecCrypto.sha256B64(body));
        CanonicalString as200 = CanonicalString.response("-|-|PS256", "srv-sign-2026-12-01", null, null, "GET", "/api/me", "-", h.get("QM-Sec-Ts"), h.get("QM-Sec-Resp-Id"), null, 200,
                "application/json", null, null, QmSecCrypto.sha256B64(body));
        assertThat(QmSecCrypto.pssVerify(serverSign, as401.bytes(), Base64Url.decode(h.get("QM-Sec-Sig")))).isTrue();
        assertThat(QmSecCrypto.pssVerify(serverSign, as200.bytes(), Base64Url.decode(h.get("QM-Sec-Sig")))).as("a 401 cannot be replayed as a 200").isFalse();
    }

    @Test
    void everyEncryptedResponseUsesAFreshKeyIvAndResponseId() {
        ResponseSealer sealer = sealer();
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        ResponseSealer.Sealed a = sealer.seal(s1Context(), 200, "application/json", body), b = sealer.seal(s1Context(), 200, "application/json", body);
        assertThat(a.headers().get("QM-Sec-Iv")).isNotEqualTo(b.headers().get("QM-Sec-Iv"));
        assertThat(a.headers().get("QM-Sec-Resp-Id")).isNotEqualTo(b.headers().get("QM-Sec-Resp-Id"));
        assertThat(a.headers().get("QM-Sec-Ek")).isNotEqualTo(b.headers().get("QM-Sec-Ek"));
        assertThat(a.body()).isNotEqualTo(b.body());
        assertThat(a.body()).hasSize(2 + 16);
    }
}
