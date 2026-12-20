package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.apisec.Base64Url;
import com.project.quizmasterbackend.apisec.CanonicalString;
import com.project.quizmasterbackend.apisec.Canonicalizer;
import com.project.quizmasterbackend.apisec.QmSec;
import com.project.quizmasterbackend.apisec.QmSecCrypto;
import com.project.quizmasterbackend.apisec.RsaKeys;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.interfaces.RSAPublicKey;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * A Java stand-in for the browser of Phase 16.7 in the integration tests: it holds one activated device (the two RSA-3072 key pairs of
 * {@link DeviceTestSupport.Dev}), builds sealed requests (sign-only or encrypted, with every part of the envelope changeable for the attack tests)
 * and opens the server's answers (signature checked with the TEST ONLY server signing key, body decrypted with the device's encryption key).
 */
final class SealClient {

    static final String SERVER_ENC_KID = "srv-enc-2026-12-01";
    static final String SERVER_SIGN_KID = "srv-sign-2026-12-01";

    final DeviceTestSupport.Dev dev;
    final String token;
    final ObjectMapper json = new ObjectMapper();
    final RSAPublicKey serverEnc = publicKey("TEST-ONLY-server-enc.public.pem");
    final RSAPublicKey serverSign = publicKey("TEST-ONLY-server-sign.public.pem");

    SealClient(DeviceTestSupport.Dev dev, String token) {
        this.dev = dev;
        this.token = token;
    }

    static RSAPublicKey publicKey(String resource) {
        try (InputStream in = SealClient.class.getResourceAsStream("/qmsec/test-only-keys/" + resource)) {
            return RsaKeys.parsePublicSpki(RsaKeys.pemBody(new String(in.readAllBytes(), StandardCharsets.US_ASCII), "PUBLIC KEY"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Every changeable part of one request. {@code null} means "use the correct value". */
    static final class Spec {
        HttpMethod method = HttpMethod.POST;
        String url;                       // path and query as sent
        byte[] body = new byte[0];        // plaintext
        String contentType;               // plaintext type; null: JSON when there is a body
        boolean encrypt;
        boolean wantEncryptedAnswer = true;
        String idempotencyKey;
        long ts = System.currentTimeMillis();
        String nonce, rid, kid = SERVER_ENC_KID, ckid, cekid, alg;
        boolean noEnvelope;
        Consumer<Map<String, String>> headerTamper;       // after signing
        Consumer<byte[][]> bodyTamper;                    // after signing, on [0] = the HTTP body
        String signedPath, signedQuery;                   // sign for another path/query than the one sent
        byte[] corruptCiphertextBeforeSigning;            // sign over a body that is not valid ciphertext
        Consumer<byte[][]> keyTamperBeforeSigning;        // on [0] = ek, [1] = iv
        String token;

        Spec json(String text) {
            body = text.getBytes(StandardCharsets.UTF_8);
            return this;
        }
    }

    /** What the client remembers of a call to check the answer. */
    record Sent(String method, String path, String query, String ckid, String cekid, String rid) {
    }

    record Call(MockHttpServletRequestBuilder builder, Sent sent) {
    }

    Call build(Spec s) {
        String url = s.url;
        String rawPath = url.contains("?") ? url.substring(0, url.indexOf('?')) : url;
        String rawQuery = url.contains("?") ? url.substring(url.indexOf('?') + 1) : null;
        String path = Canonicalizer.path(s.signedPath != null ? s.signedPath : rawPath);
        String query = Canonicalizer.query(s.signedQuery != null ? s.signedQuery : rawQuery);
        String method = s.method.name();
        String ctype = s.body.length == 0 ? null : s.contentType != null ? s.contentType : QmSec.JSON_TYPE;
        String rid = s.rid != null ? s.rid : QmSecCrypto.newUuid();
        String nonce = s.nonce != null ? s.nonce : Base64Url.encode(QmSecCrypto.randomBytes(16));
        String ckid = s.ckid != null ? s.ckid : dev.sigKid;
        String cekid = s.cekid != null ? ("-".equals(s.cekid) ? null : s.cekid) : (s.wantEncryptedAnswer ? dev.encKid : null);
        String alg = s.alg != null ? s.alg : s.encrypt ? QmSec.ALG_ENCRYPTED : QmSec.ALG_SIGN_ONLY;
        String kid = s.encrypt ? s.kid : null;
        String tsText = Long.toString(s.ts);

        MockHttpServletRequestBuilder b = request(s.method, java.net.URI.create(url));
        String bearer = s.token != null ? s.token : token;
        if (bearer != null) b.header("Authorization", "Bearer " + bearer);
        Sent sent = new Sent(method, path, query, ckid, cekid, rid);
        if (s.noEnvelope) {
            if (s.body.length > 0) b.contentType(ctype).content(s.body);
            if (s.idempotencyKey != null) b.header("Idempotency-Key", s.idempotencyKey);
            return new Call(b, sent);
        }
        byte[] ek = null, iv = null, httpBody = s.body;
        String ekHash = null, ivText = null;
        if (s.encrypt) {
            byte[] aes = QmSecCrypto.randomBytes(32);
            iv = QmSecCrypto.randomBytes(12);
            ek = QmSecCrypto.oaepWrap(serverEnc, aes);
            if (s.keyTamperBeforeSigning != null) {
                byte[][] k = {ek, iv};
                s.keyTamperBeforeSigning.accept(k);
                ek = k[0];
                iv = k[1];
            }
            ekHash = QmSecCrypto.sha256B64(ek);
            ivText = Base64Url.encode(iv);
            CanonicalString head = CanonicalString.request(alg, kid, ckid, cekid, method, path, query, tsText, nonce, rid, s.idempotencyKey, ctype, ekHash, ivText, QmSec.EMPTY_BODY_HASH);
            httpBody = QmSecCrypto.aesGcmEncrypt(aes, iv.length == 12 ? iv : new byte[12], head.aad(), s.body);
            if (s.corruptCiphertextBeforeSigning != null) httpBody = s.corruptCiphertextBeforeSigning;
        }
        CanonicalString c = CanonicalString.request(alg, kid, ckid, cekid, method, path, query, tsText, nonce, rid, s.idempotencyKey, ctype, ekHash, ivText,
                QmSecCrypto.sha256B64(httpBody));
        String sig = Base64Url.encode(QmSecCrypto.pssSign(dev.sig.getPrivate(), c.bytes()));
        Map<String, String> h = new LinkedHashMap<>();
        h.put("QM-Sec-Version", QmSec.VERSION);
        h.put("QM-Sec-Alg", alg);
        h.put("QM-Sec-Kid", kid == null ? "-" : kid);
        h.put("QM-Sec-Ckid", ckid);
        h.put("QM-Sec-Cekid", cekid == null ? "-" : cekid);
        h.put("QM-Sec-Ts", tsText);
        h.put("QM-Sec-Nonce", nonce);
        h.put("QM-Sec-Rid", rid);
        h.put("QM-Sec-Content-Type", ctype == null ? "-" : ctype);
        if (s.encrypt) {
            h.put("QM-Sec-Ek", Base64Url.encode(ek));
            h.put("QM-Sec-Iv", ivText);
        }
        h.put("QM-Sec-Sig", sig);
        if (s.idempotencyKey != null) h.put("Idempotency-Key", s.idempotencyKey);
        if (s.headerTamper != null) s.headerTamper.accept(h);
        byte[][] bodyRef = {httpBody};
        if (s.bodyTamper != null) s.bodyTamper.accept(bodyRef);
        h.forEach(b::header);
        if (bodyRef[0].length > 0 || s.encrypt) b.contentType(s.encrypt ? QmSec.ENCRYPTED_CONTENT_TYPE : ctype).content(bodyRef[0]);
        return new Call(b, sent);
    }

    /** What came back, after the client's own checks of spec 7.2. */
    record Opened(int status, boolean signed, boolean verified, boolean encrypted, byte[] plain, String contentType, MockHttpServletResponse raw) {
        String text() {
            return new String(plain, StandardCharsets.UTF_8);
        }

        JsonNode json() {
            try {
                return new ObjectMapper().readTree(plain);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        String code() {
            return json().path("error").path("code").asText();
        }
    }

    Opened open(MockHttpServletResponse res, Sent sent) {
        byte[] http = res.getContentAsByteArray();
        String sigText = res.getHeader("QM-Sec-Sig");
        if (sigText == null) return new Opened(res.getStatus(), false, false, false, http, res.getContentType(), res);
        String alg = res.getHeader("QM-Sec-Alg");
        boolean encrypted = QmSec.ALG_ENCRYPTED.equals(alg);
        String ctype = res.getHeader("QM-Sec-Content-Type");
        String ekText = res.getHeader("QM-Sec-Ek"), ivText = res.getHeader("QM-Sec-Iv");
        String cekid = res.getHeader("QM-Sec-Cekid");
        CanonicalString c = CanonicalString.response(alg, res.getHeader("QM-Sec-Kid"), "-".equals(res.getHeader("QM-Sec-Ckid")) ? null : sent.ckid(),
                "-".equals(cekid) ? null : cekid, sent.method(), sent.path(), sent.query(), res.getHeader("QM-Sec-Ts"), res.getHeader("QM-Sec-Resp-Id"), sent.rid(),
                res.getStatus(), "-".equals(ctype) ? null : ctype, ekText == null ? null : QmSecCrypto.sha256B64(Base64Url.decode(ekText)), ivText, QmSecCrypto.sha256B64(http));
        boolean ok = QmSecCrypto.pssVerify(serverSign, c.bytes(), Base64Url.decode(sigText)) && SERVER_SIGN_KID.equals(res.getHeader("QM-Sec-Kid"))
                && sent.rid().equals(res.getHeader("QM-Sec-Rid"));
        byte[] plain = http;
        if (encrypted) {
            byte[] aes = QmSecCrypto.oaepUnwrap(dev.enc.getPrivate(), Base64Url.decode(ekText));
            plain = QmSecCrypto.aesGcmDecrypt(aes, Base64Url.decode(ivText), c.aad(), http);
        }
        return new Opened(res.getStatus(), true, ok, encrypted, plain, "-".equals(ctype) ? null : ctype, res);
    }
}
