package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.PublicHomeView;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class PublicHomeCacheTest {

    /** A clock the test moves by hand. */
    static class Manual extends Clock {
        Instant now = Instant.parse("2026-12-18T10:00:00Z");

        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    final Manual clock = new Manual();
    final PublicHomeCache cache = new PublicHomeCache(Duration.ofSeconds(60), clock);
    final AtomicInteger loads = new AtomicInteger();

    PublicHomeView load() {
        loads.incrementAndGet();
        return new PublicHomeView(List.of(), List.of(), List.of());
    }

    @Test
    void servesTheSameRowsFor60SecondsThenLoadsAgain() {
        PublicHomeView first = cache.get(this::load);
        clock.now = clock.now.plusSeconds(59);
        assertThat(cache.get(this::load)).isSameAs(first);
        assertThat(loads).hasValue(1);
        clock.now = clock.now.plusSeconds(1);
        assertThat(cache.get(this::load)).isNotSameAs(first);
        assertThat(loads).hasValue(2);
    }

    @Test
    void evictForcesAReload() {
        cache.get(this::load);
        cache.evict();
        cache.get(this::load);
        assertThat(loads).hasValue(2);
    }

    @Test
    void evictAfterCommitWithoutATransactionEvictsAtOnce() {
        cache.get(this::load);
        cache.evictAfterCommit();
        cache.get(this::load);
        assertThat(loads).hasValue(2);
    }
}
