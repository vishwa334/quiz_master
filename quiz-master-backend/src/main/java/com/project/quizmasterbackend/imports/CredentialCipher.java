package com.project.quizmasterbackend.imports;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * AES-256-GCM for the temporary passwords kept between commit and the one-time download. The key is 32 bytes, base64,
 * from the environment variable CREDENTIALS_KEY (property app.credentials-key); the application does not start without
 * a valid key. Every value gets its own random 12-byte IV; the stored text is base64(iv + ciphertext + tag). The
 * "context" (import id and row number) is authenticated too, so a ciphertext cannot be moved to another row.
 */
@Component
public class CredentialCipher {

    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final String HINT = "CREDENTIALS_KEY must be a base64-encoded 32-byte key. Generate one with: openssl rand -base64 32";

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public CredentialCipher(@Value("${app.credentials-key:}") String base64Key) {
        this.key = parseKey(base64Key);
    }

    static SecretKeySpec parseKey(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) throw new IllegalStateException("CREDENTIALS_KEY is not set. " + HINT);
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("CREDENTIALS_KEY is not valid base64. " + HINT);
        }
        if (raw.length != 32) throw new IllegalStateException("CREDENTIALS_KEY must decode to exactly 32 bytes (found " + raw.length + "). " + HINT);
        return new SecretKeySpec(raw, "AES");
    }

    public String encrypt(String plain, String context) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt the credential");
        }
    }

    /** @throws IllegalStateException when the value was changed, belongs to another context or the key is wrong */
    public String decrypt(String stored, String context) {
        try {
            byte[] all = Base64.getDecoder().decode(stored);
            if (all.length <= IV_BYTES) throw new IllegalStateException("Stored credential is damaged");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, all, 0, IV_BYTES));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(all, IV_BYTES, all.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (AEADBadTagException | IllegalArgumentException e) {
            throw new IllegalStateException("Stored credential is damaged or the key is wrong");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not decrypt the credential");
        }
    }
}
