package com.project.quizmasterbackend.support;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class AttemptRulesTest {

    static final Instant START = Instant.parse("2026-12-19T10:00:00Z");

    @Test
    void deadlineIsStartPlusDurationWhenThereIsNoWindowEnd() {
        assertThat(AttemptRules.deadline(START, 30, null)).isEqualTo(START.plus(Duration.ofMinutes(30)));
    }

    @Test
    void deadlineIsCappedAtWindowEndPlusOneDuration() {
        // started one minute before the window closes: still gets the full 30 minutes (cap = end + 30 = 10:31 + ... )
        Instant windowEnd = START.plus(Duration.ofMinutes(1));
        assertThat(AttemptRules.deadline(START, 30, windowEnd)).isEqualTo(START.plus(Duration.ofMinutes(30)));
        // a window that ends well after never shortens the attempt
        assertThat(AttemptRules.deadline(START, 30, START.plus(Duration.ofDays(1)))).isEqualTo(START.plus(Duration.ofMinutes(30)));
    }

    @Test
    void staffPreviewingAfterTheWindowGetsNoCap() {
        Instant windowEnd = START.minus(Duration.ofDays(2));
        assertThat(AttemptRules.deadline(START, 30, windowEnd)).isEqualTo(START.plus(Duration.ofMinutes(30)));
    }

    @Test
    void noDurationFallsBackToTheLongestDuration() {
        assertThat(AttemptRules.deadline(START, null, null)).isEqualTo(START.plus(Duration.ofMinutes(600)));
    }

    @Test
    void savesAreAcceptedUntilTheGraceAfterTheDeadline() {
        Instant deadline = START.plus(Duration.ofMinutes(30));
        assertThat(AttemptRules.acceptsSave(deadline, deadline)).isTrue();
        assertThat(AttemptRules.acceptsSave(deadline, deadline.plusSeconds(5))).isTrue();
        assertThat(AttemptRules.acceptsSave(deadline, deadline.plusSeconds(6))).isFalse();
    }
}
