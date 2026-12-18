package com.project.quizmasterbackend.email;

import java.time.Duration;

/** Wait before the next attempt, by the number of attempts already made: 1 m, 5 m, 30 m, 2 h, 12 h. */
public final class Backoff {

    public static final int MAX_ATTEMPTS = 5;

    private static final Duration[] DELAYS = {
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(12)
    };

    private Backoff() {
    }

    /** @param attemptsMade 1-based number of the attempt that just failed (values above 5 use the last delay) */
    public static Duration afterAttempt(int attemptsMade) {
        if (attemptsMade < 1) throw new IllegalArgumentException("attemptsMade must be at least 1");
        return DELAYS[Math.min(attemptsMade, DELAYS.length) - 1];
    }
}
