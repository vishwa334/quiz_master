package com.project.quizmasterbackend.support;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VerificationCodesTest {

    @Test
    void codesHaveTheAgreedShapeAndNoLookAlikes() {
        for (int i = 0; i < 200; i++) {
            assertThat(VerificationCodes.newResultCode()).matches("QM-[2-9A-HJKMNP-TV-Z]{4}-[2-9A-HJKMNP-TV-Z]{4}");
            assertThat(VerificationCodes.newCertificateCode()).matches("QC-[2-9A-HJKMNP-TV-Z]{4}-[2-9A-HJKMNP-TV-Z]{4}");
        }
        assertThat(VerificationCodes.resultCodes(50)).hasSize(50);
    }

    @Test
    void typedCodesAreNormalised() {
        assertThat(VerificationCodes.normalise("qm-7k3d-9xpa")).isEqualTo("QM-7K3D-9XPA");
        assertThat(VerificationCodes.normalise(" QM 7K3D 9XPA ")).isEqualTo("QM-7K3D-9XPA");
        assertThat(VerificationCodes.normalise("QC7K3D9XPA")).isEqualTo("QC-7K3D-9XPA");
        assertThat(VerificationCodes.isCertificate("QC-7K3D-9XPA")).isTrue();
        assertThat(VerificationCodes.isCertificate("QM-7K3D-9XPA")).isFalse();
    }

    @Test
    void anythingElseIsNotACode() {
        assertThat(VerificationCodes.normalise(null)).isNull();
        assertThat(VerificationCodes.normalise("")).isNull();
        assertThat(VerificationCodes.normalise("QM-7K3D")).isNull();
        assertThat(VerificationCodes.normalise("XX-7K3D-9XPA")).isNull();
        assertThat(VerificationCodes.normalise("QM-0K3D-9XPA")).as("0 is not in the alphabet").isNull();
        assertThat(VerificationCodes.normalise("QM-7K3D-9XPA-EXTRA")).isNull();
        assertThat(VerificationCodes.normalise("' OR 1=1 --")).isNull();
    }
}
