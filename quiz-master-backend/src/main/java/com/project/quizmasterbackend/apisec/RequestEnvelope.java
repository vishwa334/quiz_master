package com.project.quizmasterbackend.apisec;

import java.util.List;
import java.util.function.Function;

/**
 * The parsed and format-checked headers of a qm-sec/1 request (spec 4.1). It carries decoded values only; nothing here proves the signature.
 * {@link #parse} implements the format checks of step 6 of the server flow (6.2) except the ones that need the route policy (DG-2, DG-3) and the
 * HTTP Content-Type of a sign-only body.
 *
 * @param encrypted   true for A256GCM|RSA-OAEP-256|PS256, false for -|-|PS256
 * @param kid         server encryption key id, or null for "-" (sign-only)
 * @param cekid       client encryption key id the response must be wrapped to, or null for "-"
 * @param contentType content type of the plaintext body, or null for "-" (empty body)
 * @param ek          wrapped AES key (384 bytes), null when sign-only
 * @param iv          12-byte IV, null when sign-only
 * @param sig         PSS signature (384 bytes)
 */
public record RequestEnvelope(boolean encrypted, String kid, String ckid, String cekid, long ts, String tsText, String nonce, String rid,
                              String contentType, byte[] ek, byte[] iv, byte[] sig, String idempotencyKey) {

    /** The most header bytes qm-sec/1 may use together (spec 4.5). */
    public static final int MAX_HEADER_BYTES = 2048;

    /**
     * @param headers returns every value of a header (empty or null when absent); used to detect duplicates
     * @throws SecException SEC_VERSION_UNSUPPORTED for another version, SEC_ENVELOPE_INVALID for any other format problem
     */
    public static RequestEnvelope parse(Function<String, List<String>> headers) {
        String version = single(headers, QmSecHeaders.VERSION, true);
        if (!QmSec.VERSION.equals(version)) {
            throw new SecException(SecCode.SEC_VERSION_UNSUPPORTED, java.util.Map.of("supported", QmSec.VERSION));
        }
        String alg = single(headers, QmSecHeaders.ALG, true);
        boolean encrypted;
        if (QmSec.ALG_ENCRYPTED.equals(alg)) encrypted = true;
        else if (QmSec.ALG_SIGN_ONLY.equals(alg)) encrypted = false;
        else throw invalid();

        String kid = dashToNull(single(headers, QmSecHeaders.KID, true));
        if (encrypted == (kid == null)) throw invalid();                       // "-" if and only if sign-only
        if (kid != null && !QmSec.SERVER_KEY_ID.matcher(kid).matches()) throw invalid();
        if (kid != null && !kid.startsWith("srv-enc-")) throw invalid();

        String ckid = single(headers, QmSecHeaders.CKID, true);
        if (!QmSec.CLIENT_SIG_KEY_ID.matcher(ckid).matches()) throw invalid();
        String cekid = dashToNull(single(headers, QmSecHeaders.CEKID, true));
        if (cekid != null && !QmSec.CLIENT_ENC_KEY_ID.matcher(cekid).matches()) throw invalid();

        String tsText = single(headers, QmSecHeaders.TS, true);
        if (!QmSec.TS.matcher(tsText).matches()) throw invalid();
        String nonce = single(headers, QmSecHeaders.NONCE, true);
        if (nonce.length() != QmSec.NONCE_CHARS || Base64Url.tryDecode(nonce) == null) throw invalid();
        String rid = single(headers, QmSecHeaders.RID, true);
        if (!QmSec.isUuidV4(rid)) throw invalid();
        String contentType = dashToNull(single(headers, QmSecHeaders.CONTENT_TYPE, true));
        if (contentType != null && !QmSec.JSON_TYPE.equals(contentType) && !QmSec.MULTIPART_TYPE.matcher(contentType).matches()) throw invalid();

        byte[] ek = null, iv = null;
        String ekText = single(headers, QmSecHeaders.EK, false), ivText = single(headers, QmSecHeaders.IV, false);
        if (encrypted) {
            if (ekText == null || ivText == null) throw invalid();
            if (ekText.length() != QmSec.RSA_B64_CHARS || ivText.length() != QmSec.IV_CHARS) throw invalid();
            ek = Base64Url.decode(ekText);
            iv = Base64Url.decode(ivText);
        } else if (ekText != null || ivText != null) {
            throw invalid();
        }
        String sigText = single(headers, QmSecHeaders.SIG, true);
        if (sigText.length() != QmSec.RSA_B64_CHARS) throw invalid();
        byte[] sig = Base64Url.decode(sigText);

        String idem = single(headers, QmSecHeaders.IDEMPOTENCY_KEY, false);
        if (idem != null && !QmSec.isUuidV4(idem)) throw new SecException(SecCode.IDEMPOTENCY_KEY_INVALID);

        long totalBytes = 0;
        for (String name : List.of(QmSecHeaders.VERSION, QmSecHeaders.ALG, QmSecHeaders.KID, QmSecHeaders.CKID, QmSecHeaders.CEKID, QmSecHeaders.TS,
                QmSecHeaders.NONCE, QmSecHeaders.RID, QmSecHeaders.CONTENT_TYPE, QmSecHeaders.EK, QmSecHeaders.IV, QmSecHeaders.SIG)) {
            String v = single(headers, name, false);
            if (v != null) totalBytes += name.length() + v.length() + 4;      // "Name: value" and the line end
        }
        if (totalBytes > MAX_HEADER_BYTES) throw invalid();
        return new RequestEnvelope(encrypted, kid, ckid, cekid, Long.parseLong(tsText), tsText, nonce, rid, contentType, ek, iv, sig, idem);
    }

    /** The alg line value of this envelope. */
    public String alg() {
        return encrypted ? QmSec.ALG_ENCRYPTED : QmSec.ALG_SIGN_ONLY;
    }

    /**
     * The request canonical string (5.5) with lines 7 to 9 from the real HTTP request.
     *
     * @param method        canonical method of the request ({@link Canonicalizer#method})
     * @param canonicalPath {@link Canonicalizer#path} of the raw request URI
     * @param canonicalQuery {@link Canonicalizer#query} of the raw query string
     * @param httpBody      the HTTP body bytes exactly as received (ciphertext and tag when encrypted)
     */
    public CanonicalString canonical(String method, String canonicalPath, String canonicalQuery, byte[] httpBody) {
        return CanonicalString.request(alg(), kid, ckid, cekid, method, canonicalPath, canonicalQuery, tsText, nonce, rid, idempotencyKey,
                contentType, ek == null ? null : QmSecCrypto.sha256B64(ek), iv == null ? null : Base64Url.encode(iv), QmSecCrypto.sha256B64(httpBody));
    }

    /** The nonce identity of spec 10.2: SHA-256 of "qm-sec/1", LF, ckid, LF, nonce. */
    public byte[] nonceHash() {
        return QmSecCrypto.sha256((QmSec.VERSION + "\n" + ckid + "\n" + nonce).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- helpers

    private static String single(Function<String, List<String>> headers, String name, boolean required) {
        List<String> values = headers.apply(name);
        if (values == null || values.isEmpty()) {
            if (required) throw invalid();
            return null;
        }
        if (values.size() != 1) throw invalid();
        String v = values.get(0);
        if (v == null || v.isEmpty() || !v.equals(v.strip()) || v.length() > 1024) throw invalid();
        return v;
    }

    private static String dashToNull(String v) {
        return "-".equals(v) ? null : v;
    }

    private static SecException invalid() {
        return new SecException(SecCode.SEC_ENVELOPE_INVALID);
    }
}
