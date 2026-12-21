package com.project.quizmasterbackend.apisec;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The 17-line canonical string that is signed (spec 5.5 request, 5.6 response) and the AES-GCM additional data, which is its first 14 lines (5.7).
 * Lines are joined by one LF with no trailing LF. Every line is 1 or more printable ASCII characters (0x20 to 0x7E); an absent value is "-".
 */
public final class CanonicalString {

    public static final int LINES = 17;
    public static final int AAD_LINES = 14;

    private final List<String> lines;

    private CanonicalString(List<String> lines) {
        for (String line : lines) {
            if (line == null || line.isEmpty()) throw new SecException(SecCode.SEC_ENVELOPE_INVALID);
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (c < 0x20 || c > 0x7E) throw new SecException(SecCode.SEC_ENVELOPE_INVALID);
            }
        }
        this.lines = List.copyOf(lines);
    }

    /**
     * Request canonical string. Method, path and query must be the canonical forms of the real HTTP request (never client-supplied copies);
     * alg is the QM-Sec-Alg value; kid, cekid, idempotencyKey, contentType, ekHash and iv may be null for "-".
     */
    public static CanonicalString request(String alg, String kid, String ckid, String cekid, String method, String path, String query,
                                          String ts, String nonce, String rid, String idempotencyKey, String contentType,
                                          String ekHash, String iv, String bodyHash) {
        List<String> l = new ArrayList<>(LINES);
        l.add(QmSec.VERSION);
        l.add("REQ");
        l.add(alg);
        l.add(dash(kid));
        l.add(ckid);
        l.add(dash(cekid));
        l.add(method);
        l.add(path);
        l.add(query);
        l.add(ts);
        l.add(nonce);
        l.add(rid);
        l.add(dash(idempotencyKey));
        l.add(dash(contentType));
        l.add(dash(ekHash));
        l.add(dash(iv));
        l.add(bodyHash);
        return new CanonicalString(l);
    }

    /** Response canonical string; method, path and query are those of the request; ckid and rid are the echoed values or null for "-". */
    public static CanonicalString response(String alg, String kid, String ckid, String cekid, String method, String path, String query,
                                           String ts, String respId, String rid, int status, String contentType,
                                           String ekHash, String iv, String bodyHash) {
        List<String> l = new ArrayList<>(LINES);
        l.add(QmSec.VERSION);
        l.add("RES");
        l.add(alg);
        l.add(kid);
        l.add(dash(ckid));
        l.add(dash(cekid));
        l.add(method);
        l.add(path);
        l.add(query);
        l.add(ts);
        l.add(respId);
        l.add(dash(rid));
        l.add(String.format("%03d", status));
        l.add(dash(contentType));
        l.add(dash(ekHash));
        l.add(dash(iv));
        l.add(bodyHash);
        return new CanonicalString(l);
    }

    /**
     * The proof-of-possession string of device registration or rotation (spec 9.2): version, tag (REGISTER or ROTATE), challengeId, challenge,
     * device id or null for "-" on registration, sig kid, base64url SHA-256 of the sig SPKI, enc kid, base64url SHA-256 of the enc SPKI.
     */
    public static CanonicalString proofOfPossession(String tag, String challengeId, String challenge, String deviceId, String sigKid,
                                                    String sigSpkiSha256, String encKid, String encSpkiSha256) {
        if (!tag.equals("REGISTER") && !tag.equals("ROTATE")) throw new SecException(SecCode.SEC_ENVELOPE_INVALID);
        return new CanonicalString(List.of(QmSec.VERSION, tag, challengeId, challenge, dash(deviceId), sigKid, sigSpkiSha256, encKid, encSpkiSha256));
    }

    public List<String> lines() {
        return lines;
    }

    /** The text to sign. */
    public String text() {
        return String.join("\n", lines);
    }

    public byte[] bytes() {
        return text().getBytes(StandardCharsets.UTF_8);
    }

    /** AES-GCM additional data: lines 1 to 14 (only for the 17-line request and response strings). */
    public byte[] aad() {
        if (lines.size() != LINES) throw new IllegalStateException("AAD is defined for request and response strings only");
        return String.join("\n", lines.subList(0, AAD_LINES)).getBytes(StandardCharsets.UTF_8);
    }

    private static String dash(String s) {
        return s == null ? "-" : s;
    }
}
