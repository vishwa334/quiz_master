package com.project.quizmasterbackend.imports;

import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CredentialCipherTest {

    private static String newKey() {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        return Base64.getEncoder().encodeToString(k);
    }

    @Test
    void roundTripGivesTheOriginalAndEveryEncryptionIsDifferent() {
        CredentialCipher c = new CredentialCipher(newKey());
        String a = c.encrypt("Secr3tPassw0rd", "5:2");
        String b = c.encrypt("Secr3tPassw0rd", "5:2");
        assertThat(a).isNotEqualTo(b).doesNotContain("Secr3t");
        assertThat(c.decrypt(a, "5:2")).isEqualTo("Secr3tPassw0rd");
        assertThat(c.decrypt(b, "5:2")).isEqualTo("Secr3tPassw0rd");
        // 12-byte IV + 14 bytes of text + 16-byte tag
        assertThat(Base64.getDecoder().decode(a)).hasSize(12 + 14 + 16);
    }

    @Test
    void tamperedCiphertextIsDetected() {
        CredentialCipher c = new CredentialCipher(newKey());
        byte[] raw = Base64.getDecoder().decode(c.encrypt("Secr3tPassw0rd", "5:2"));
        raw[raw.length - 20] ^= 0x01; // flip one bit in the ciphertext
        String tampered = Base64.getEncoder().encodeToString(raw);
        assertThatThrownBy(() -> c.decrypt(tampered, "5:2")).isInstanceOf(IllegalStateException.class);
        raw[raw.length - 20] ^= 0x01;
        raw[3] ^= 0x01; // flip one bit in the IV
        assertThatThrownBy(() -> c.decrypt(Base64.getEncoder().encodeToString(raw), "5:2")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void valueCannotBeMovedToAnotherRowOrOpenedWithAnotherKey() {
        CredentialCipher c = new CredentialCipher(newKey());
        String enc = c.encrypt("Secr3tPassw0rd", "5:2");
        assertThatThrownBy(() -> c.decrypt(enc, "5:3")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new CredentialCipher(newKey()).decrypt(enc, "5:2")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> c.decrypt("not base64 !!", "5:2")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void missingOrInvalidKeyFailsWithAClearMessage() {
        assertThatThrownBy(() -> new CredentialCipher("")).hasMessageContaining("CREDENTIALS_KEY is not set").hasMessageContaining("openssl rand -base64 32");
        assertThatThrownBy(() -> new CredentialCipher(null)).hasMessageContaining("not set");
        assertThatThrownBy(() -> new CredentialCipher("%%%")).hasMessageContaining("not valid base64");
        assertThatThrownBy(() -> new CredentialCipher(Base64.getEncoder().encodeToString(new byte[16]))).hasMessageContaining("32 bytes");
    }
}
