package com.project.quizmasterbackend.email;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BackoffTest {

    @Test
    void scheduleIsOneFiveThirtyMinutesTwoHoursTwelveHours() {
        assertThat(Backoff.afterAttempt(1)).isEqualTo(Duration.ofMinutes(1));
        assertThat(Backoff.afterAttempt(2)).isEqualTo(Duration.ofMinutes(5));
        assertThat(Backoff.afterAttempt(3)).isEqualTo(Duration.ofMinutes(30));
        assertThat(Backoff.afterAttempt(4)).isEqualTo(Duration.ofHours(2));
        assertThat(Backoff.afterAttempt(5)).isEqualTo(Duration.ofHours(12));
        assertThat(Backoff.afterAttempt(9)).isEqualTo(Duration.ofHours(12));
        assertThat(Backoff.MAX_ATTEMPTS).isEqualTo(5);
    }

    @Test
    void zeroAttemptsIsAProgrammingError() {
        assertThatThrownBy(() -> Backoff.afterAttempt(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
