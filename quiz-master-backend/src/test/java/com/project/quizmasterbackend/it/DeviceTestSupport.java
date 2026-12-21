package com.project.quizmasterbackend.it;

import com.project.quizmasterbackend.apisec.Base64Url;
import com.project.quizmasterbackend.apisec.CanonicalString;
import com.project.quizmasterbackend.apisec.QmSec;
import com.project.quizmasterbackend.apisec.QmSecCrypto;
import com.project.quizmasterbackend.apisec.RsaKeys;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * What a browser does in Phase 16.5, written in Java for the 16.4 tests: generate the two RSA-3072 key pairs of a device, build the registration
 * body with its proof of possession, decrypt the activation proof, and seal an activation or rotation call. Keys are generated lazily and cached
 * in a pool (RSA-3072 generation takes seconds).
 */
final class DeviceTestSupport {

    private DeviceTestSupport() {
    }

    private static final List<KeyPair> POOL = new ArrayList<>();

    static synchronized KeyPair rsa(int bits) {
        try {
            if (bits == 3072 && !POOL.isEmpty()) return POOL.remove(POOL.size() - 1);
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(bits);
            return g.generateKeyPair();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Generates 3072-bit pairs in parallel into the pool, so later devices do not wait for key generation one by one. */
    static void warm(int pairs) {
        List<KeyPair> made = java.util.stream.IntStream.range(0, pairs).parallel().mapToObj(i -> {
            try {
                KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
                g.initialize(3072);
                return g.generateKeyPair();
            } catch (java.security.GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
        }).toList();
        synchronized (DeviceTestSupport.class) {
            POOL.addAll(made);
        }
    }

    /** One device's two key pairs, as the browser would hold them. */
    static final class Dev {
        final KeyPair sig = rsa(3072), enc = rsa(3072);
        final byte[] sigSpki = sig.getPublic().getEncoded(), encSpki = enc.getPublic().getEncoded();
        final String sigKid = RsaKeys.clientKeyId(true, sigSpki), encKid = RsaKeys.clientKeyId(false, encSpki);

        Map<String, Object> keyPart(boolean signing) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kid", signing ? sigKid : encKid);
            m.put("alg", signing ? "PS256" : "RSA-OAEP-256");
            m.put("spki", Base64Url.encode(signing ? sigSpki : encSpki));
            return m;
        }

        /** The body of POST /api/security/devices (or /rotate): the proof of possession of spec 9.2 is signed with the new signing key. */
        Map<String, Object> registration(String tag, String challengeId, String challengeText, String deviceId, String label) {
            CanonicalString pop = CanonicalString.proofOfPossession(tag, challengeId, challengeText, deviceId, sigKid, RsaKeys.spkiSha256(sigSpki), encKid, RsaKeys.spkiSha256(encSpki));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("challengeId", challengeId);
            body.put("label", label);
            body.put("sigKey", keyPart(true));
            body.put("encKey", keyPart(false));
            body.put("popSig", Base64Url.encode(QmSecCrypto.pssSign(sig.getPrivate(), pop.bytes())));
            return body;
        }

        /** The secret of an encProof, decrypted with the new encryption key (spec 9.2 step 4), as base64url. */
        String secretOf(String encProof) {
            return Base64Url.encode(QmSecCrypto.oaepUnwrap(enc.getPrivate(), Base64Url.decode(encProof)));
        }

        /** A sign-only sealed POST with a JSON body, signed by this device's signing key. */
        MockHttpServletRequestBuilder sealedPost(String url, String jsonBody, String bearer) {
            return sealed(url, jsonBody, bearer, System.currentTimeMillis(), QmSecCrypto.newUuid(), null);
        }

        MockHttpServletRequestBuilder sealed(String url, String jsonBody, String bearer, long ts, String rid, String nonceOverride) {
            byte[] body = jsonBody.getBytes(StandardCharsets.UTF_8);
            String nonce = nonceOverride != null ? nonceOverride : Base64Url.encode(QmSecCrypto.randomBytes(16));
            CanonicalString c = CanonicalString.request(QmSec.ALG_SIGN_ONLY, null, sigKid, encKid, "POST", url, "-", Long.toString(ts), nonce, rid, null, QmSec.JSON_TYPE,
                    null, null, QmSecCrypto.sha256B64(body));
            String sigText = Base64Url.encode(QmSecCrypto.pssSign(sig.getPrivate(), c.bytes()));
            MockHttpServletRequestBuilder b = request(HttpMethod.POST, java.net.URI.create(url)).contentType(MediaType.APPLICATION_JSON).content(body)
                    .header("QM-Sec-Version", QmSec.VERSION).header("QM-Sec-Alg", QmSec.ALG_SIGN_ONLY).header("QM-Sec-Kid", "-")
                    .header("QM-Sec-Ckid", sigKid).header("QM-Sec-Cekid", encKid).header("QM-Sec-Ts", Long.toString(ts)).header("QM-Sec-Nonce", nonce)
                    .header("QM-Sec-Rid", rid).header("QM-Sec-Content-Type", QmSec.JSON_TYPE).header("QM-Sec-Sig", sigText);
            if (bearer != null) b.header("Authorization", "Bearer " + bearer);
            return b;
        }
    }
}
