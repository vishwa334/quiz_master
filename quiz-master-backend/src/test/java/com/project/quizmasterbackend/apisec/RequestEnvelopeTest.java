package com.project.quizmasterbackend.apisec;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Header parsing and format checks of spec 4.1 and section 2 (step 6 of the server flow). */
class RequestEnvelopeTest {

    static final JsonNode V = QmSecTestSupport.vectors();

    static void assertCode(Map<String, String> headers, SecCode code) {
        assertThatThrownBy(() -> RequestEnvelope.parse(QmSecTestSupport.headers(headers))).as(headers.toString()).isInstanceOfSatisfying(SecException.class,
                e -> assertThat(e.secCode()).isEqualTo(code));
    }

    static Map<String, String> without(Map<String, String> m, String name) {
        Map<String, String> c = new LinkedHashMap<>(m);
        c.remove(name);
        return c;
    }

    static Map<String, String> with(Map<String, String> m, String name, String value) {
        Map<String, String> c = new LinkedHashMap<>(m);
        c.put(name, value);
        return c;
    }

    @Test
    void parsesTheEncryptedAndTheSignOnlyVectors() {
        RequestEnvelope r1 = RequestEnvelope.parse(QmSecTestSupport.headers(QmSecTestSupport.r1Headers(V)));
        assertThat(r1.encrypted()).isTrue();
        assertThat(r1.kid()).isEqualTo("srv-enc-2026-12-01");
        assertThat(r1.ckid()).isEqualTo("dev-sig-pXugSGD-OB1b-2OdAc42Nw");
        assertThat(r1.cekid()).isEqualTo("dev-enc-luwEVDAYXUe4f02bWbVf_g");
        assertThat(r1.ts()).isEqualTo(1797760800123L);
        assertThat(r1.ek()).hasSize(384);
        assertThat(r1.iv()).hasSize(12);
        assertThat(r1.sig()).hasSize(384);
        assertThat(r1.contentType()).isEqualTo("application/json");
        assertThat(r1.idempotencyKey()).isNull();
        assertThat(r1.alg()).isEqualTo(QmSec.ALG_ENCRYPTED);
        RequestEnvelope r2 = RequestEnvelope.parse(QmSecTestSupport.headers(QmSecTestSupport.r2Headers(V)));
        assertThat(r2.encrypted()).isFalse();
        assertThat(r2.ek()).isNull();
        assertThat(r2.alg()).isEqualTo(QmSec.ALG_SIGN_ONLY);
    }

    @Test
    void aMissingRequiredHeaderIsRefused() {
        for (String name : List.of(QmSecHeaders.ALG, QmSecHeaders.KID, QmSecHeaders.CKID, QmSecHeaders.CEKID, QmSecHeaders.TS, QmSecHeaders.NONCE, QmSecHeaders.RID,
                QmSecHeaders.CONTENT_TYPE, QmSecHeaders.EK, QmSecHeaders.IV, QmSecHeaders.SIG)) {
            assertCode(without(QmSecTestSupport.r1Headers(V), name), SecCode.SEC_ENVELOPE_INVALID);
        }
    }

    @Test
    void anotherVersionIsUnsupportedAndCarriesTheSupportedOne() {
        assertCode(with(QmSecTestSupport.r1Headers(V), QmSecHeaders.VERSION, "qm-sec/2"), SecCode.SEC_VERSION_UNSUPPORTED);
        assertCode(with(QmSecTestSupport.r1Headers(V), QmSecHeaders.VERSION, "qm-sec/0"), SecCode.SEC_VERSION_UNSUPPORTED);
        assertThatThrownBy(() -> RequestEnvelope.parse(QmSecTestSupport.headers(with(QmSecTestSupport.r1Headers(V), QmSecHeaders.VERSION, "qm-sec/2"))))
                .isInstanceOfSatisfying(SecException.class, e -> assertThat(e.data()).containsEntry("supported", "qm-sec/1"));
    }

    @Test
    void onlyTheTwoAlgorithmTuplesAreAllowed() {
        for (String alg : new String[]{"A128GCM|RSA-OAEP-256|PS256", "A256GCM|RSA-OAEP|PS256", "A256GCM|RSA-OAEP-256|RS256", "-|-|RS256", "A256GCM|-|PS256", "a256gcm|rsa-oaep-256|ps256", "none"}) {
            assertCode(with(QmSecTestSupport.r1Headers(V), QmSecHeaders.ALG, alg), SecCode.SEC_ENVELOPE_INVALID);
        }
    }

    @Test
    void theModeMustMatchTheHeadersPresent() {
        Map<String, String> signOnly = QmSecTestSupport.r2Headers(V);
        assertCode(with(signOnly, QmSecHeaders.EK, V.get("r1").get("ek").asText()), SecCode.SEC_ENVELOPE_INVALID);          // ek in sign-only
        assertCode(with(signOnly, QmSecHeaders.IV, "oKGio6Slpqeoqaqr"), SecCode.SEC_ENVELOPE_INVALID);                         // iv in sign-only
        assertCode(with(signOnly, QmSecHeaders.KID, "srv-enc-2026-12-01"), SecCode.SEC_ENVELOPE_INVALID);                       // kid in sign-only
        assertCode(with(QmSecTestSupport.r1Headers(V), QmSecHeaders.KID, "-"), SecCode.SEC_ENVELOPE_INVALID);                  // "-" kid in encrypted
        assertCode(with(QmSecTestSupport.r1Headers(V), QmSecHeaders.KID, "srv-sign-2026-12-01"), SecCode.SEC_ENVELOPE_INVALID); // a signing key where an encryption key is required
    }

    @Test
    void malformedValuesAreRefused() {
        Map<String, String> h = QmSecTestSupport.r1Headers(V);
        assertCode(with(h, QmSecHeaders.TS, "01797760800123"), SecCode.SEC_ENVELOPE_INVALID);       // leading zero
        assertCode(with(h, QmSecHeaders.TS, "-1"), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.TS, "1797760800.5"), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.TS, "0"), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.NONCE, "8PHy8_T19vf4-fr7_P3-_"), SecCode.SEC_ENVELOPE_INVALID);  // 21 characters
        assertCode(with(h, QmSecHeaders.NONCE, "8PHy8_T19vf4-fr7_P3-_w="), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.RID, "3F1C2A4E-8B7D-4C3E-9A2B-1D2E3F405162"), SecCode.SEC_ENVELOPE_INVALID);   // upper case
        assertCode(with(h, QmSecHeaders.RID, "3f1c2a4e-8b7d-1c3e-9a2b-1d2e3f405162"), SecCode.SEC_ENVELOPE_INVALID);   // version 1
        assertCode(with(h, QmSecHeaders.CKID, V.get("cliEncKid").asText()), SecCode.SEC_ENVELOPE_INVALID);           // an ENC id where a SIG id is required
        assertCode(with(h, QmSecHeaders.CEKID, V.get("cliSigKid").asText()), SecCode.SEC_ENVELOPE_INVALID);          // a SIG id where an ENC id is required
        assertCode(with(h, QmSecHeaders.IV, "oKGio6Slpqeoqaq"), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.EK, h.get(QmSecHeaders.EK).substring(1)), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.SIG, h.get(QmSecHeaders.SIG) + "A"), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.SIG, h.get(QmSecHeaders.SIG).substring(0, 511) + "="), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.CONTENT_TYPE, "text/plain"), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.CONTENT_TYPE, "application/json; charset=utf-8"), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.CONTENT_TYPE, "multipart/form-data"), SecCode.SEC_ENVELOPE_INVALID);
    }

    @Test
    void multipartPlaintextTypeIsAcceptedWithOneSpaceAndABoundary() {
        Map<String, String> h = QmSecTestSupport.r1Headers(V);
        assertThat(RequestEnvelope.parse(QmSecTestSupport.headers(with(h, QmSecHeaders.CONTENT_TYPE, "multipart/form-data; boundary=----WebKitFormBoundary7MA4YWxk"))).contentType())
                .startsWith("multipart/form-data; boundary=");
        assertCode(with(h, QmSecHeaders.CONTENT_TYPE, "multipart/form-data;  boundary=abc"), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.CONTENT_TYPE, "multipart/form-data; boundary=" + "a".repeat(71)), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.CONTENT_TYPE, "multipart/form-data; boundary=a b"), SecCode.SEC_ENVELOPE_INVALID);
    }

    @Test
    void duplicateEmptyOrPaddedHeadersAreRefused() {
        Map<String, String> h = QmSecTestSupport.r1Headers(V);
        Function<String, List<String>> dup = name -> name.equals(QmSecHeaders.NONCE) ? List.of(h.get(name), h.get(name)) : QmSecTestSupport.headers(h).apply(name);
        assertThatThrownBy(() -> RequestEnvelope.parse(dup)).isInstanceOfSatisfying(SecException.class, e -> assertThat(e.secCode()).isEqualTo(SecCode.SEC_ENVELOPE_INVALID));
        assertCode(with(h, QmSecHeaders.NONCE, ""), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.NONCE, " " + h.get(QmSecHeaders.NONCE)), SecCode.SEC_ENVELOPE_INVALID);
        assertCode(with(h, QmSecHeaders.NONCE, h.get(QmSecHeaders.NONCE) + " "), SecCode.SEC_ENVELOPE_INVALID);
    }

    @Test
    void anIdempotencyKeyMustBeAUuidV4() {
        Map<String, String> h = QmSecTestSupport.r1Headers(V);
        assertThat(RequestEnvelope.parse(QmSecTestSupport.headers(with(h, QmSecHeaders.IDEMPOTENCY_KEY, "9b2e4c1d-5a6f-4e7d-8c9b-0a1b2c3d4e5f"))).idempotencyKey())
                .isEqualTo("9b2e4c1d-5a6f-4e7d-8c9b-0a1b2c3d4e5f");
        assertCode(with(h, QmSecHeaders.IDEMPOTENCY_KEY, "not-a-uuid"), SecCode.IDEMPOTENCY_KEY_INVALID);
    }

    @Test
    void theIdempotencyKeyIsALineOfTheSignedString() {
        Map<String, String> h = with(QmSecTestSupport.r1Headers(V), QmSecHeaders.IDEMPOTENCY_KEY, "9b2e4c1d-5a6f-4e7d-8c9b-0a1b2c3d4e5f");
        RequestEnvelope e = RequestEnvelope.parse(QmSecTestSupport.headers(h));
        CanonicalString c = e.canonical("PUT", "/api/attempts/91/answers/402", "-", new byte[]{1});
        assertThat(c.lines().get(12)).isEqualTo("9b2e4c1d-5a6f-4e7d-8c9b-0a1b2c3d4e5f");
    }

    @Test
    void theNonceIdentityIsScopedToTheKeyAndIgnoresTheBody() {
        RequestEnvelope a = RequestEnvelope.parse(QmSecTestSupport.headers(QmSecTestSupport.r1Headers(V)));
        Map<String, String> other = with(QmSecTestSupport.r1Headers(V), QmSecHeaders.CKID, "dev-sig-AAAAAAAAAAAAAAAAAAAAAA");
        RequestEnvelope b = RequestEnvelope.parse(QmSecTestSupport.headers(other));
        assertThat(a.nonceHash()).isNotEqualTo(b.nonceHash());
        assertThat(a.nonceHash()).isEqualTo(QmSecCrypto.sha256(QmSecTestSupport.utf8("qm-sec/1\n" + a.ckid() + "\n" + a.nonce())));
    }

    @Test
    void qmSecHeadersUsedByTheCorsConfigurationCoverEveryHeaderOfTheSpec() {
        assertThat(QmSecHeaders.CORS_ALLOWED).containsExactly("QM-Sec-Version", "QM-Sec-Alg", "QM-Sec-Kid", "QM-Sec-Ckid", "QM-Sec-Cekid", "QM-Sec-Ts", "QM-Sec-Nonce",
                "QM-Sec-Rid", "QM-Sec-Content-Type", "QM-Sec-Ek", "QM-Sec-Iv", "QM-Sec-Sig", "QM-Sec-Ticket", "Idempotency-Key");
        assertThat(QmSecHeaders.CORS_EXPOSED).containsExactly("QM-Sec-Version", "QM-Sec-Alg", "QM-Sec-Kid", "QM-Sec-Ckid", "QM-Sec-Cekid", "QM-Sec-Ts", "QM-Sec-Resp-Id",
                "QM-Sec-Rid", "QM-Sec-Content-Type", "QM-Sec-Ek", "QM-Sec-Iv", "QM-Sec-Sig", "QM-Sec-Rotate", "Idempotent-Replayed", "Retry-After");
    }
}
