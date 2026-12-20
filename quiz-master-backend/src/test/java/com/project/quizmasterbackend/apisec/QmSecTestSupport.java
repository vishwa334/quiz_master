package com.project.quizmasterbackend.apisec;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Test helper for the qm-sec/1 tests: the shared test vectors of docs/security/16.1-PROTOCOL-SPEC.md section 17 (src/test/resources/qmsec/vectors.json)
 * and the four TEST ONLY key pairs of its Appendix A (src/test/resources/qmsec/test-only-keys). Those keys protect nothing and are public on purpose.
 */
final class QmSecTestSupport {

    private QmSecTestSupport() {
    }

    static final String KEYS = "/qmsec/test-only-keys/TEST-ONLY-";

    static JsonNode vectors() {
        try (InputStream in = QmSecTestSupport.class.getResourceAsStream("/qmsec/vectors.json")) {
            return new ObjectMapper().readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The text of a TEST ONLY key file. name: server-enc, server-sign, client-enc or client-sign; kind: private or public. */
    static String pem(String name, String kind) {
        try (InputStream in = QmSecTestSupport.class.getResourceAsStream(KEYS + name + "." + kind + ".pem")) {
            return new String(in.readAllBytes(), StandardCharsets.US_ASCII);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static RSAPrivateCrtKey privateKey(String name) {
        return RsaKeys.parsePrivatePkcs8(RsaKeys.pemBody(pem(name, "private"), "PRIVATE KEY"));
    }

    static byte[] spki(String name) {
        return RsaKeys.pemBody(pem(name, "public"), "PUBLIC KEY");
    }

    static RSAPublicKey publicKey(String name) {
        return RsaKeys.parsePublicSpki(spki(name));
    }

    /** A server key as the key ring holds it, from a TEST ONLY pair. */
    static ServerKey serverKey(String kid, KeyUse use, String name) {
        RSAPrivateCrtKey priv = privateKey(name);
        int year = Integer.parseInt(kid.substring(kid.length() - 10, kid.length() - 6));
        int month = Integer.parseInt(kid.substring(kid.length() - 5, kid.length() - 3));
        java.time.LocalDate created = java.time.LocalDate.of(year, month, 1);
        return new ServerKey(kid, use, priv, RsaKeys.publicOf(priv), created, use == KeyUse.ENC ? created.plusDays(90) : created.plusYears(1));
    }

    /** Header lookup for {@link RequestEnvelope#parse}: single values. */
    static Function<String, List<String>> headers(Map<String, String> map) {
        Map<String, String> lower = new LinkedHashMap<>();
        map.forEach((k, v) -> lower.put(k.toLowerCase(java.util.Locale.ROOT), v));
        return name -> {
            String v = lower.get(name.toLowerCase(java.util.Locale.ROOT));
            return v == null ? List.of() : List.of(v);
        };
    }

    /** The request headers of test vector R1 (spec 17.2). */
    static Map<String, String> r1Headers(JsonNode v) {
        JsonNode r1 = v.get("r1");
        Map<String, String> h = new LinkedHashMap<>();
        h.put(QmSecHeaders.VERSION, QmSec.VERSION);
        h.put(QmSecHeaders.ALG, r1.get("alg").asText());
        h.put(QmSecHeaders.KID, r1.get("kid").asText());
        h.put(QmSecHeaders.CKID, r1.get("ckid").asText());
        h.put(QmSecHeaders.CEKID, r1.get("cekid").asText());
        h.put(QmSecHeaders.TS, r1.get("ts").asText());
        h.put(QmSecHeaders.NONCE, r1.get("nonce").asText());
        h.put(QmSecHeaders.RID, r1.get("rid").asText());
        h.put(QmSecHeaders.CONTENT_TYPE, r1.get("ctype").asText());
        h.put(QmSecHeaders.EK, r1.get("ek").asText());
        h.put(QmSecHeaders.IV, r1.get("iv").asText());
        h.put(QmSecHeaders.SIG, r1.get("sig").asText());
        return h;
    }

    /** The request headers of test vector R2 (spec 17.3, sign-only GET). */
    static Map<String, String> r2Headers(JsonNode v) {
        JsonNode r2 = v.get("r2");
        Map<String, String> h = new LinkedHashMap<>();
        h.put(QmSecHeaders.VERSION, QmSec.VERSION);
        h.put(QmSecHeaders.ALG, QmSec.ALG_SIGN_ONLY);
        h.put(QmSecHeaders.KID, "-");
        h.put(QmSecHeaders.CKID, v.get("cliSigKid").asText());
        h.put(QmSecHeaders.CEKID, "-");
        h.put(QmSecHeaders.TS, r2.get("ts").asText());
        h.put(QmSecHeaders.NONCE, r2.get("nonce").asText());
        h.put(QmSecHeaders.RID, r2.get("rid").asText());
        h.put(QmSecHeaders.CONTENT_TYPE, "-");
        h.put(QmSecHeaders.SIG, r2.get("sig").asText());
        return h;
    }

    static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    /** The spec file, or null when the test runs without the docs folder (the module is built on its own). */
    static String specText() {
        Path p = Path.of("..", "docs", "security", "16.1-PROTOCOL-SPEC.md");
        try {
            return Files.exists(p) ? Files.readString(p, StandardCharsets.UTF_8) : null;
        } catch (IOException e) {
            return null;
        }
    }

}
