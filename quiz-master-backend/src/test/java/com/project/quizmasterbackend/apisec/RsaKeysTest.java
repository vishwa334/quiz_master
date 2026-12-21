package com.project.quizmasterbackend.apisec;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.RSAKeyGenParameterSpec;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Key rules of spec 3.2: RSA, exactly 3072 bits, exponent 65537, SPKI with the rsaEncryption algorithm; nothing else is accepted. */
class RsaKeysTest {

    static KeyPair rsa2048, rsa4096, rsa3072Exp17, pss3072, ec;

    @BeforeAll
    static void generate() throws Exception {
        rsa2048 = rsa(2048, RSAKeyGenParameterSpec.F4);
        rsa4096 = rsa(4096, RSAKeyGenParameterSpec.F4);
        rsa3072Exp17 = rsa(3072, BigInteger.valueOf(65539));
        KeyPairGenerator pss = KeyPairGenerator.getInstance("RSASSA-PSS");
        pss.initialize(new RSAKeyGenParameterSpec(3072, RSAKeyGenParameterSpec.F4));
        pss3072 = pss.generateKeyPair();
        KeyPairGenerator e = KeyPairGenerator.getInstance("EC");
        e.initialize(256);
        ec = e.generateKeyPair();
    }

    static KeyPair rsa(int bits, BigInteger exponent) throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(new RSAKeyGenParameterSpec(bits, exponent));
        return g.generateKeyPair();
    }

    @Test
    void theTestKeysAreAcceptedAndKeepTheirSpkiBytes() {
        assertThat(RsaKeys.parsePublicSpki(QmSecTestSupport.spki("client-sign")).getEncoded()).isEqualTo(QmSecTestSupport.spki("client-sign"));
    }

    @Test
    void aWrongKeySizeIsRefused() {
        assertThatThrownBy(() -> RsaKeys.parsePublicSpki(rsa2048.getPublic().getEncoded())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("3072");
        assertThatThrownBy(() -> RsaKeys.parsePublicSpki(rsa4096.getPublic().getEncoded())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("3072");
        assertThatThrownBy(() -> RsaKeys.parsePrivatePkcs8(rsa2048.getPrivate().getEncoded())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("3072");
    }

    @Test
    void aWrongPublicExponentIsRefused() {
        assertThatThrownBy(() -> RsaKeys.parsePublicSpki(rsa3072Exp17.getPublic().getEncoded())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("65537");
        assertThatThrownBy(() -> RsaKeys.parsePrivatePkcs8(rsa3072Exp17.getPrivate().getEncoded())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("65537");
    }

    @Test
    void anSpkiWithTheRsaPssAlgorithmIdentifierIsRefused() {
        assertThat(pss3072.getPublic().getAlgorithm()).isEqualTo("RSASSA-PSS");
        assertThatThrownBy(() -> RsaKeys.parsePublicSpki(pss3072.getPublic().getEncoded())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("rsaEncryption");
        assertThatThrownBy(() -> RsaKeys.parsePrivatePkcs8(pss3072.getPrivate().getEncoded())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("rsaEncryption");
    }

    @Test
    void aNonRsaKeyGarbageAndTrailingBytesAreRefused() {
        assertThatThrownBy(() -> RsaKeys.parsePublicSpki(ec.getPublic().getEncoded())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RsaKeys.parsePublicSpki(new byte[]{1, 2, 3})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RsaKeys.parsePublicSpki(new byte[0])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RsaKeys.parsePublicSpki(null)).isInstanceOf(IllegalArgumentException.class);
        byte[] spki = QmSecTestSupport.spki("client-sign");
        byte[] trailing = Arrays.copyOf(spki, spki.length + 1);
        assertThatThrownBy(() -> RsaKeys.parsePublicSpki(trailing)).isInstanceOf(IllegalArgumentException.class);
        byte[] truncated = Arrays.copyOf(spki, spki.length - 1);
        assertThatThrownBy(() -> RsaKeys.parsePublicSpki(truncated)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pemBodyNeedsExactlyOneBlockOfTheRightKind() {
        String pem = QmSecTestSupport.pem("server-enc", "private");
        assertThat(RsaKeys.pemBody(pem, "PRIVATE KEY")).isNotEmpty();
        assertThatThrownBy(() -> RsaKeys.pemBody(pem, "PUBLIC KEY")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RsaKeys.pemBody(pem + pem, "PRIVATE KEY")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RsaKeys.pemBody("-----BEGIN PRIVATE KEY-----\n!!!!\n-----END PRIVATE KEY-----", "PRIVATE KEY")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RsaKeys.pemBody("", "PRIVATE KEY")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void clientKeyIdsAreTwentyTwoCharactersAfterThePrefix() {
        String sig = RsaKeys.clientKeyId(true, QmSecTestSupport.spki("client-sign")), enc = RsaKeys.clientKeyId(false, QmSecTestSupport.spki("client-enc"));
        assertThat(QmSec.CLIENT_SIG_KEY_ID.matcher(sig).matches()).isTrue();
        assertThat(QmSec.CLIENT_ENC_KEY_ID.matcher(enc).matches()).isTrue();
        assertThat(QmSec.CLIENT_ENC_KEY_ID.matcher(sig).matches()).as("a SIG id is not an ENC id").isFalse();
        assertThat(QmSec.KEY_ID.matcher(sig).matches()).isTrue();
    }
}
