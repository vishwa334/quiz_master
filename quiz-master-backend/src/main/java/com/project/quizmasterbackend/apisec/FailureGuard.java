package com.project.quizmasterbackend.apisec;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Spec 13 SEC_RATE_LIMITED: 30 refused sealed calls of one signed-in person within 5 minutes block that person's sealed calls for 5 minutes. The key
 * is the signed-in person (the filter only counts after the sign-in token was accepted), not the network address, so a shared proxy address cannot
 * lock other people out. Only refusals count (report-only would-be refusals do not).
 */
@Component
public class FailureGuard {

    static final int LIMIT = 30;
    static final long WINDOW_MILLIS = 5 * 60_000L;
    static final long BLOCK_MILLIS = 5 * 60_000L;

    private final Clock clock;
    private final Map<Long, Deque<Long>> failures = new HashMap<>();
    private final Map<Long, Long> blockedUntil = new HashMap<>();

    public FailureGuard(Clock apiSecurityClock) {
        this.clock = apiSecurityClock;
    }

    /** Seconds the person must still wait, or 0 when not blocked. */
    public synchronized int blockedSeconds(long user) {
        Long until = blockedUntil.get(user);
        long now = clock.millis();
        if (until == null) return 0;
        if (until <= now) {
            blockedUntil.remove(user);
            return 0;
        }
        return (int) Math.max(1, (until - now + 999) / 1000);
    }

    public synchronized void refused(long user) {
        long now = clock.millis();
        Deque<Long> d = failures.computeIfAbsent(user, k -> new ArrayDeque<>());
        while (!d.isEmpty() && now - d.peekFirst() > WINDOW_MILLIS) d.removeFirst();
        d.addLast(now);
        if (d.size() >= LIMIT) {
            blockedUntil.put(user, now + BLOCK_MILLIS);
            d.clear();
        }
        if (failures.size() > 10_000) failures.clear();
        if (blockedUntil.size() > 10_000) blockedUntil.clear();
    }

    public synchronized void reset() {
        failures.clear();
        blockedUntil.clear();
    }
}
