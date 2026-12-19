package com.project.quizmasterbackend.support;

import java.time.Duration;
import java.time.Instant;

/** Time rules of an attempt (pure). Every instant is a server time. */
public final class AttemptRules {

    /** When a quiz has no duration the attempt may run for the longest duration a quiz can have. */
    public static final int FALLBACK_MINUTES = QuizRules.MAX_DURATION;

    /** A save that reaches the server this long after the deadline is still accepted (network delay of the last autosave). */
    public static final Duration SAVE_GRACE = Duration.ofSeconds(5);

    private AttemptRules() {
    }

    /**
     * started + duration, but never later than the end of the exam window plus one duration (the rule of the old exam
     * page: a student who starts at the last minute still gets their time, and no more).
     */
    public static Instant deadline(Instant startedAt, Integer durationMinutes, Instant windowEnd) {
        Duration duration = Duration.ofMinutes(durationMinutes == null ? FALLBACK_MINUTES : durationMinutes);
        Instant deadline = startedAt.plus(duration);
        if (windowEnd != null) {
            Instant cap = windowEnd.plus(duration);
            if (cap.isBefore(deadline) && cap.isAfter(startedAt)) deadline = cap; // staff may preview after the window: then no cap
        }
        return deadline;
    }

    /** True while an answer may still be saved: up to the deadline plus the save grace. */
    public static boolean acceptsSave(Instant deadlineAt, Instant now) {
        return !now.isAfter(deadlineAt.plus(SAVE_GRACE));
    }
}
