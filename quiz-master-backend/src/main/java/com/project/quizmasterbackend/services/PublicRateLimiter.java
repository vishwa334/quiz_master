package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * A small per-address limit for public endpoints that anyone can call without signing in (the verification page): at most
 * {@code app.public.verify-rate-per-minute} requests per address in each one-minute window, then 429 RATE_LIMITED until the next window.
 * Kept in memory (each server counts for itself); finished windows are dropped as the table grows. 0 switches the limit off.
 */
@Component
public class PublicRateLimiter {

    static final long WINDOW_MILLIS = 60_000;
    static final int CLEAN_ABOVE = 10_000;

    private record Window(long start, int count, long length) {
    }

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final int perMinute;
    private final LongSupplier clock;

    @Autowired
    public PublicRateLimiter(@Value("${app.public.verify-rate-per-minute:30}") int perMinute) {
        this(perMinute, System::currentTimeMillis);
    }

    PublicRateLimiter(int perMinute, LongSupplier clock) {
        this.perMinute = perMinute;
        this.clock = clock;
    }

    /** Counts one request of this address; throws 429 when it is over the limit. */
    public void check(String address) {
        if (perMinute <= 0) return;
        long now = clock.getAsLong();
        if (count(address == null ? "?" : address, WINDOW_MILLIS, now) > perMinute) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many checks. Please wait a minute and try again.");
        }
    }

    /**
     * A named limit with its own window (for example "forgot:ip:1.2.3.4", 5 requests, 15 minutes): throws 429 RATE_LIMITED when this is
     * more than {@code max} requests of the key inside the current window. The first request of a window starts it; it ends
     * {@code window} later. Not affected by the per-minute setting. The key is never part of the message (it can hold an address).
     */
    public void check(String key, int max, java.time.Duration window) {
        long length = window.toMillis();
        if (count(key, length, clock.getAsLong()) > max) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests. Please wait a while and try again.");
        }
    }

    private int count(String key, long length, long now) {
        if (windows.size() > CLEAN_ABOVE) windows.entrySet().removeIf(e -> now - e.getValue().start() >= e.getValue().length());
        return windows.compute(key, (k, old) ->
                old == null || now - old.start() >= length ? new Window(now, 1, length) : new Window(old.start(), old.count() + 1, length)).count();
    }
}
