package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CertificateStatusTest {

    @Test
    void issuedMovesToRevokedAndNothingMovesBack() {
        assertThat(CertificateStatus.ISSUED.allowedNext()).containsExactly(CertificateStatus.REVOKED);
        assertThat(CertificateStatus.REVOKED.allowedNext()).isEmpty();
        assertThat(CertificateStatus.ISSUED.canMoveTo(CertificateStatus.ISSUED)).isFalse();
    }

    @Test
    void revokeRecordsWhoWhenAndWhyAndCannotRepeat() {
        Certificate c = new Certificate();
        Instant now = Instant.now();
        c.revoke(7L, "Cheating found", now);
        assertThat(c.getStatus()).isEqualTo(CertificateStatus.REVOKED);
        assertThat(c.getRevokedBy()).isEqualTo(7L);
        assertThat(c.getRevokedAt()).isEqualTo(now);
        assertThat(c.getRevokeReason()).isEqualTo("Cheating found");
        assertThatThrownBy(() -> c.revoke(7L, "again", now)).isInstanceOf(ConflictException.class);
    }

    @Test
    void reviewModesDecideWhatIsShown() {
        assertThat(ReviewMode.SCORE_ONLY.allowsReview()).isFalse();
        assertThat(ReviewMode.MY_ANSWERS.allowsReview()).isTrue();
        assertThat(ReviewMode.MY_ANSWERS.showsCorrectAnswers()).isFalse();
        assertThat(ReviewMode.FULL.showsCorrectAnswers()).isTrue();
    }
}
