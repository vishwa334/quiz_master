package com.project.quizmasterbackend.apisec;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * Key parsing and key ids of qm-sec/1 (spec 3.2). Every key is RSA, exactly 3072 bits, public exponent 65537, exchanged as SPKI DER whose
 * algorithm is rsaEncryption (an id-RSASSA-PSS or id-RSAES-OAEP SPKI is refused). The messages of the exceptions are for operators and logs;
 * a caller that answers a client uses one generic code (SEC_REGISTRATION_INVALID) and never repeats them.
 */
public final class RsaKeys {

    /** SPKI SHA-256 of the four TEST ONLY keys of docs/security/16.1-PROTOCOL-SPEC.md section 17.1 (server enc, server sign, client enc, client sign): they are public and protect nothing. */
    public static final java.util.Set<String> TEST_ONLY_FINGERPRINTS = java.util.Set.of(
            "X5iCTr_a9PwdqeocM3_xjTHnsVAjvfmI1K8GDxGUcEM",
            "RtQszPYARQqdSezEqsZDaqoAZpBz_IelDITVPQPg6FE",
            "luwEVDAYXUe4f02bWbVf_giomiXC0MUxPmFmDQhclfg",
            "pXugSGD-OB1b-2OdAc42N3Aseh1QrTTR7_u-ngiG46w");

    private RsaKeys() {
    }

    /** Parses and checks a public key given as SPKI DER. */
    public static RSAPublicKey parsePublicSpki(byte[] spki) {
        if (spki == null || spki.length == 0 || spki.length > 1024) throw new IllegalArgumentException("not an SPKI of a 3072-bit RSA key");
        if (!Der.isRsaEncryption(Der.spkiAlgorithmIdentifier(spki))) throw new IllegalArgumentException("the key algorithm is not rsaEncryption");
        PublicKey key;
        try {
            key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(spki));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("the public key cannot be read");
        }
        if (!(key instanceof RSAPublicKey rsa)) throw new IllegalArgumentException("not an RSA key");
        if (!Arrays.equals(key.getEncoded(), spki)) throw new IllegalArgumentException("the SPKI is not in canonical DER form");
        checkParameters(rsa.getModulus(), rsa.getPublicExponent());
        return rsa;
    }

    /** Parses and checks a private key given as PKCS#8 DER (RSA with the CRT values); the public key is derived from it. */
    public static RSAPrivateCrtKey parsePrivatePkcs8(byte[] pkcs8) {
        if (pkcs8 == null || pkcs8.length == 0 || pkcs8.length > 4096) throw new IllegalArgumentException("not a PKCS#8 private key of a 3072-bit RSA key");
        if (!Der.isRsaEncryption(Der.pkcs8AlgorithmIdentifier(pkcs8))) throw new IllegalArgumentException("the key algorithm is not rsaEncryption");
        java.security.PrivateKey key;
        try {
            key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("the private key cannot be read");
        }
        if (!(key instanceof RSAPrivateCrtKey crt)) throw new IllegalArgumentException("the private key has no CRT values");
        checkParameters(crt.getModulus(), crt.getPublicExponent());
        return crt;
    }

    /** The public key that belongs to a private CRT key. */
    public static RSAPublicKey publicOf(RSAPrivateCrtKey key) {
        try {
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(key.getModulus(), key.getPublicExponent()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("cannot derive the public key", e);
        }
    }

    private static void checkParameters(BigInteger modulus, BigInteger exponent) {
        if (modulus.bitLength() != QmSec.RSA_BITS) throw new IllegalArgumentException("the modulus must be exactly " + QmSec.RSA_BITS + " bits");
        if (!exponent.equals(QmSec.RSA_EXPONENT)) throw new IllegalArgumentException("the public exponent must be 65537");
    }

    /** SHA-256 of the SPKI DER, base64url (43 characters): the fingerprint column of spec 17.1. */
    public static String spkiSha256(byte[] spki) {
        return Base64Url.encode(sha256(spki));
    }

    /** Client key id (D5): "dev-sig-" or "dev-enc-" plus base64url of the first 16 bytes of SHA-256(SPKI DER). */
    public static String clientKeyId(boolean signing, byte[] spki) {
        return (signing ? "dev-sig-" : "dev-enc-") + Base64Url.encode(Arrays.copyOf(sha256(spki), 16));
    }

    /** Standard PEM of a PKCS#8 or SPKI body: strips the armour lines and decodes; empty or malformed input is rejected. */
    public static byte[] pemBody(String pem, String label) {
        String begin = "-----BEGIN " + label + "-----", end = "-----END " + label + "-----";
        String text = pem.replace("\r", "").strip();
        if (!text.startsWith(begin) || !text.endsWith(end)) throw new IllegalArgumentException("expected a PEM block \"" + label + "\"");
        String body = text.substring(begin.length(), text.length() - end.length());
        if (body.contains("-----")) throw new IllegalArgumentException("expected exactly one PEM block");
        String compact = body.replaceAll("\\s", "");
        if (compact.isEmpty() || !compact.matches("[A-Za-z0-9+/]+={0,2}")) throw new IllegalArgumentException("the PEM body is not valid base64");
        try {
            return Base64.getDecoder().decode(compact.getBytes(StandardCharsets.US_ASCII));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("the PEM body is not valid base64");
        }
    }

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
