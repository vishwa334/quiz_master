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

    @Test
    void aNamedLimitHasItsOwnCountAndLength() {
        AtomicLong now = new AtomicLong(1_000_000);
        PublicRateLimiter l = new PublicRateLimiter(1, now::get);
        java.time.Duration quarter = java.time.Duration.ofMinutes(15);
        for (int i = 0; i < 3; i++) l.check("forgot:ip:1.1.1.1", 3, quarter);
        assertThatThrownBy(() -> l.check("forgot:ip:1.1.1.1", 3, quarter)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.status().value()).isEqualTo(429);
            assertThat(e.code()).isEqualTo("RATE_LIMITED");
        });
        l.check("forgot:ip:2.2.2.2", 3, quarter); // another key counts alone
        now.addAndGet(14 * 60_000);
        assertThatThrownBy(() -> l.check("forgot:ip:1.1.1.1", 3, quarter)).isInstanceOf(ApiException.class); // still the same window
        now.addAndGet(61_000);
        l.check("forgot:ip:1.1.1.1", 3, quarter); // 15 minutes later: a new window
        // the per-minute check of the verification page is a separate count
        l.check("1.1.1.1");
    }

    @Test
    void failuresAreCountedByHitAndClearedByForget() {
        AtomicLong now = new AtomicLong(1_000_000);
        PublicRateLimiter l = new PublicRateLimiter(1, now::get);
        java.time.Duration quarter = java.time.Duration.ofMinutes(15);
        for (int i = 0; i < 3; i++) {
            l.ensureBelow("login:pair:a", 3, quarter);   // checking never counts
            l.ensureBelow("login:pair:a", 3, quarter);
            l.hit("login:pair:a", quarter);
        }
        assertThatThrownBy(() -> l.ensureBelow("login:pair:a", 3, quarter)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.status().value()).isEqualTo(429);
            assertThat(e.code()).isEqualTo("RATE_LIMITED");
        });
        l.ensureBelow("login:pair:b", 3, quarter); // another key
        l.ensureBelow("login:pair:a", 0, quarter); // 0 = off
        l.forget("login:pair:a");
        l.ensureBelow("login:pair:a", 3, quarter);
        // a window that ended lets the key in again
        for (int i = 0; i < 3; i++) l.hit("login:pair:c", quarter);
        assertThatThrownBy(() -> l.ensureBelow("login:pair:c", 3, quarter)).isInstanceOf(ApiException.class);
        now.addAndGet(15 * 60_000 + 1);
        l.ensureBelow("login:pair:c", 3, quarter);
    }
}
