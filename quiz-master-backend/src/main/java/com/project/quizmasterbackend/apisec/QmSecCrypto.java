package com.project.quizmasterbackend.apisec;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PSSParameterSpec;

/**
 * The algorithm suite of qm-sec/1 (spec 3.1), with every parameter explicit:
 * AES-256-GCM (96-bit IV, 128-bit tag, output ciphertext followed by tag), RSA-OAEP with SHA-256 and MGF1-SHA-256 and an empty label
 * (Java's "OAEPWithSHA-256AndMGF1Padding" would use MGF1-SHA-1, so the parameter spec below is mandatory), RSA-PSS with SHA-256, MGF1-SHA-256, salt 32, trailer 1,
 * and SHA-256. None of these methods leaks which step failed: decrypt problems are one SEC_DECRYPT_FAILED, a signature that does not verify is false.
 */
public final class QmSecCrypto {

    private static final SecureRandom RANDOM = new SecureRandom();

    private QmSecCrypto() {
    }

    // ---------------------------------------------------------------- random, digest

    public static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    public static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** base64url(SHA-256(bytes)): lines 15 (ek hash) and 17 (body hash) of the canonical string. */
    public static String sha256B64(byte[] data) {
        return Base64Url.encode(sha256(data));
    }

    public static String sha256B64(String text) {
        return sha256B64(text.getBytes(StandardCharsets.UTF_8));
    }

    /** A fresh UUID version 4 in lower case (java.util.UUID.randomUUID is version 4 from a SecureRandom). */
    public static String newUuid() {
        return java.util.UUID.randomUUID().toString();
    }

    // ---------------------------------------------------------------- AES-256-GCM

    /** Returns ciphertext followed by the 16-byte tag. */
    public static byte[] aesGcmEncrypt(byte[] key, byte[] iv, byte[] aad, byte[] plaintext) {
        try {
            return aesGcm(Cipher.ENCRYPT_MODE, key, iv, aad, plaintext);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM encryption failed", e);
        }
    }

    /** Input is ciphertext followed by the tag; any failure (key, IV, AAD or tag) is SEC_DECRYPT_FAILED. */
    public static byte[] aesGcmDecrypt(byte[] key, byte[] iv, byte[] aad, byte[] ciphertextAndTag) {
        try {
            if (key == null || key.length != QmSec.AES_KEY_BYTES || iv == null || iv.length != QmSec.GCM_IV_BYTES
                    || ciphertextAndTag == null || ciphertextAndTag.length < QmSec.GCM_TAG_BITS / 8) {
                throw new SecException(SecCode.SEC_DECRYPT_FAILED);
            }
            return aesGcm(Cipher.DECRYPT_MODE, key, iv, aad, ciphertextAndTag);
        } catch (GeneralSecurityException | RuntimeException e) {
            throw e instanceof SecException s ? s : new SecException(SecCode.SEC_DECRYPT_FAILED);
        }
    }

    private static byte[] aesGcm(int mode, byte[] key, byte[] iv, byte[] aad, byte[] input) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(QmSec.GCM_TAG_BITS, iv));
        cipher.updateAAD(aad);
        return cipher.doFinal(input);
    }

    // ---------------------------------------------------------------- RSA-OAEP-256

    private static OAEPParameterSpec oaepSpec() {
        return new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
    }

    /** Wraps a 32-byte AES key to a public key. */
    public static byte[] oaepWrap(PublicKey key, byte[] aesKey) {
        try {
            Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, oaepSpec());
            return cipher.doFinal(aesKey);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("RSA-OAEP wrap failed", e);
        }
    }

    /** Unwraps; any failure is SEC_DECRYPT_FAILED. */
    public static byte[] oaepUnwrap(PrivateKey key, byte[] wrapped) {
        try {
            Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, oaepSpec());
            return cipher.doFinal(wrapped);
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new SecException(SecCode.SEC_DECRYPT_FAILED);
        }
    }

    /**
     * Server step 12 (spec 6.2): unwrap the AES key (must give 32 bytes) and decrypt with the AAD. When the unwrap or the key length fails, a GCM
     * decryption with a random key is still run so that the failure takes about as long as a tag failure; every failure is the same SEC_DECRYPT_FAILED.
     */
    public static byte[] decryptPayload(PrivateKey encKey, byte[] wrappedKey, byte[] iv, byte[] aad, byte[] ciphertextAndTag) {
        byte[] aesKey;
        try {
            aesKey = oaepUnwrap(encKey, wrappedKey);
            if (aesKey.length != QmSec.AES_KEY_BYTES) throw new SecException(SecCode.SEC_DECRYPT_FAILED);
        } catch (SecException e) {
            try {
                aesGcmDecrypt(randomBytes(QmSec.AES_KEY_BYTES), iv, aad, ciphertextAndTag);
            } catch (SecException ignored) {
                // expected: the tag of a random key never verifies
            }
            throw new SecException(SecCode.SEC_DECRYPT_FAILED);
        }
        return aesGcmDecrypt(aesKey, iv, aad, ciphertextAndTag);
    }

    // ---------------------------------------------------------------- RSA-PSS (PS256)

    private static PSSParameterSpec pssSpec() {
        return new PSSParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, QmSec.PSS_SALT_BYTES, 1);
    }

    public static byte[] pssSign(PrivateKey key, byte[] data) {
        try {
            Signature s = Signature.getInstance("RSASSA-PSS");
            s.setParameter(pssSpec());
            s.initSign(key);
            s.update(data);
            return s.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("RSA-PSS signing failed", e);
        }
    }

    /** True only for a valid PS256 signature; anything malformed is false, never an exception. */
    public static boolean pssVerify(PublicKey key, byte[] data, byte[] signature) {
        try {
            if (signature == null || signature.length != QmSec.RSA_BYTES) return false;
            Signature s = Signature.getInstance("RSASSA-PSS");
            s.setParameter(pssSpec());
            s.initVerify(key);
            s.update(data);
            return s.verify(signature);
        } catch (GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }
}
