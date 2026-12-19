package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ApiException;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PublicRateLimiterTest {

    @Test
    void allowsTheLimitThenAnswers429UntilTheNextMinute() {
        AtomicLong now = new AtomicLong(1_000_000);
        PublicRateLimiter l = new PublicRateLimiter(3, now::get);
        for (int i = 0; i < 3; i++) l.check("1.1.1.1");
        assertThatThrownBy(() -> l.check("1.1.1.1")).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.status().value()).isEqualTo(429);
            assertThat(e.code()).isEqualTo("RATE_LIMITED");
        });
        l.check("2.2.2.2"); // another address has its own count
        now.addAndGet(59_000);
        assertThatThrownBy(() -> l.check("1.1.1.1")).isInstanceOf(ApiException.class);
        now.addAndGet(1_001);
        l.check("1.1.1.1");
    }

    @Test
    void zeroSwitchesTheLimitOff() {
        PublicRateLimiter l = new PublicRateLimiter(0, () -> 0);
        for (int i = 0; i < 1000; i++) l.check("x");
    }
}
