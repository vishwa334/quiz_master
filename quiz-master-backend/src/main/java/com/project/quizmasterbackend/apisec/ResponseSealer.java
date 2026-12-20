package com.project.quizmasterbackend.apisec;

import java.security.interfaces.RSAPublicKey;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Builds a sealed response (spec 4.3, 5.6, 7.1): signs the 17-line response canonical string with the current server signing key and, when a client
 * encryption key is given, encrypts the body to it (fresh AES-256 key and IV, RSA-OAEP wrap, AES-GCM with the first 14 lines as AAD).
 * It only builds bytes and headers; the servlet filter that applies them to a real response is 16.6.
 */
public final class ResponseSealer {

    /**
     * What the response is about. {@code ckid} and {@code rid} are the echoes of the request's QM-Sec-Ckid and QM-Sec-Rid when they were syntactically
     * valid, else null. {@code clientEncKey} and {@code cekid} are both set for an encrypted response, both null for a sign-only one.
     */
    public record Context(String method, String canonicalPath, String canonicalQuery, String ckid, String rid, String cekid, RSAPublicKey clientEncKey) {
        public boolean encrypted() {
            return clientEncKey != null;
        }
    }

    /** A sealed response: the status, the HTTP Content-Type (null for no body), the body bytes and the QM-Sec-* headers. */
    public record Sealed(int status, String httpContentType, byte[] body, Map<String, String> headers) {
    }

    /** The random parts of a response; tests fix them to reproduce the deterministic test vector S1. */
    public record Entropy(byte[] aesKey, byte[] iv, String respId, long tsMillis) {
    }

    private final ServerKeyProvider keys;
    private final LongSupplier clockMillis;

    public ResponseSealer(ServerKeyProvider keys, LongSupplier clockMillis) {
        this.keys = keys;
        this.clockMillis = clockMillis;
    }

    /**
     * @param contentType type of the plaintext body (verbatim, printable ASCII, at most 200 characters), null for no body
     * @param plaintext   the body, empty for none
     */
    public Sealed seal(Context ctx, int status, String contentType, byte[] plaintext) {
        return seal(ctx, status, contentType, plaintext, new Entropy(QmSecCrypto.randomBytes(QmSec.AES_KEY_BYTES), QmSecCrypto.randomBytes(QmSec.GCM_IV_BYTES),
                QmSecCrypto.newUuid(), clockMillis.getAsLong()));
    }

    public Sealed seal(Context ctx, int status, String contentType, byte[] plaintext, Entropy e) {
        if (contentType != null && (contentType.length() > 200 || contentType.isEmpty())) throw new SecException(SecCode.SEC_ENVELOPE_INVALID);
        ServerKey signKey = keys.currentSignKey();
        boolean encrypted = ctx.encrypted();
        String alg = encrypted ? QmSec.ALG_ENCRYPTED : QmSec.ALG_SIGN_ONLY;
        String ts = Long.toString(e.tsMillis());

        byte[] httpBody = plaintext;
        String ekHash = null, ivText = null;
        byte[] ek = null;
        if (encrypted) {
            ivText = Base64Url.encode(e.iv());
            ek = QmSecCrypto.oaepWrap(ctx.clientEncKey(), e.aesKey());
            ekHash = QmSecCrypto.sha256B64(ek);
            // the AAD covers lines 1 to 14, none of which depends on the ciphertext, so it is built before the body hash is known
            CanonicalString head = CanonicalString.response(alg, signKey.kid(), ctx.ckid(), ctx.cekid(), ctx.method(), ctx.canonicalPath(), ctx.canonicalQuery(),
                    ts, e.respId(), ctx.rid(), status, contentType, ekHash, ivText, QmSec.EMPTY_BODY_HASH);
            httpBody = QmSecCrypto.aesGcmEncrypt(e.aesKey(), e.iv(), head.aad(), plaintext);
        }
        CanonicalString canonical = CanonicalString.response(alg, signKey.kid(), ctx.ckid(), ctx.cekid(), ctx.method(), ctx.canonicalPath(), ctx.canonicalQuery(),
                ts, e.respId(), ctx.rid(), status, contentType, ekHash, ivText, QmSecCrypto.sha256B64(httpBody));
        byte[] sig = QmSecCrypto.pssSign(signKey.privateKey(), canonical.bytes());

        Map<String, String> h = new LinkedHashMap<>();
        h.put(QmSecHeaders.VERSION, QmSec.VERSION);
        h.put(QmSecHeaders.ALG, alg);
        h.put(QmSecHeaders.KID, signKey.kid());
        h.put(QmSecHeaders.CKID, ctx.ckid() == null ? "-" : ctx.ckid());
        h.put(QmSecHeaders.CEKID, ctx.cekid() == null ? "-" : ctx.cekid());
        h.put(QmSecHeaders.TS, ts);
        h.put(QmSecHeaders.RESP_ID, e.respId());
        h.put(QmSecHeaders.RID, ctx.rid() == null ? "-" : ctx.rid());
        h.put(QmSecHeaders.CONTENT_TYPE, contentType == null ? "-" : contentType);
        if (encrypted) {
            h.put(QmSecHeaders.EK, Base64Url.encode(ek));
            h.put(QmSecHeaders.IV, ivText);
        }
        h.put(QmSecHeaders.SIG, Base64Url.encode(sig));
        String httpType = encrypted ? QmSec.ENCRYPTED_CONTENT_TYPE : contentType;
        return new Sealed(status, httpType, httpBody, h);
    }
}
