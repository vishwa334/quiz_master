package com.project.quizmasterbackend.apisec;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Base64UrlTest {

    @Test
    void encodesWithoutPaddingAndUsesTheUrlAlphabet() {
        assertThat(Base64Url.encode(new byte[]{(byte) 0xfb, (byte) 0xff})).isEqualTo("-_8");
        assertThat(Base64Url.encode(new byte[]{1})).isEqualTo("AQ");
        assertThat(Base64Url.encode(new byte[0])).isEmpty();
        assertThat(Base64Url.decode("-_8")).containsExactly((byte) 0xfb, (byte) 0xff);
    }

    @Test
    void rejectsPaddingForeignCharactersWhitespaceBadLengthAndNonCanonicalInput() {
        for (String bad : new String[]{"AQ==", "AQ=", "A+8", "A/8", "AQ ", " AQ", "A\nQ", "A", "AAAAA", "AR", "AAB", "\u00e9\u00e9", "AQ\u0000"}) {
            assertThat(Base64Url.tryDecode(bad)).as("[" + bad + "]").isNull();
            assertThatThrownBy(() -> Base64Url.decode(bad)).isInstanceOfSatisfying(SecException.class, e -> assertThat(e.secCode()).isEqualTo(SecCode.SEC_ENVELOPE_INVALID));
        }
        assertThat(Base64Url.tryDecode(null)).isNull();
        // "AR" has non-zero trailing bits: it decodes to 0x01 but would re-encode as "AQ", so it is not canonical
        assertThat(Base64Url.tryDecode("AQ")).containsExactly(1);
    }

    @Test
    void roundTripsRandomBytesOfEveryLength() {
        for (int n = 0; n < 70; n++) {
            byte[] b = QmSecCrypto.randomBytes(n);
            assertThat(Base64Url.decode(Base64Url.encode(b))).isEqualTo(b);
        }
    }
}
