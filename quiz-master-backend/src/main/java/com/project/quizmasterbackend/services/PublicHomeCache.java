package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.PublicHomeView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;

/**
 * The home page's Featured / Popular / Latest rows, kept in memory for 60 seconds (the rows are the same for every
 * visitor). Anything that changes what the rows show (publish, unpublish, archive, a pin change, an owner being
 * suspended or reactivated, a public link change) evicts it, after the change is committed so a reader can never put the
 * old rows back. Memory use is one small object.
 */
@Component
public class PublicHomeCache {

    private record Entry(PublicHomeView value, Instant expiresAt) {
    }

    private final Duration ttl;
    private final Clock clock;
    private volatile Entry entry;

    @org.springframework.beans.factory.annotation.Autowired
    public PublicHomeCache(@Value("${app.public.home-cache-seconds:60}") long seconds) {
        this(Duration.ofSeconds(seconds), Clock.systemUTC());
    }

    PublicHomeCache(Duration ttl, Clock clock) {
        this.ttl = ttl;
        this.clock = clock;
    }

    /** The cached rows, or the result of the loader (which is then cached). */
    public PublicHomeView get(Supplier<PublicHomeView> loader) {
        Instant now = clock.instant();
        Entry e = entry;
        if (e != null && now.isBefore(e.expiresAt())) return e.value();
        PublicHomeView fresh = loader.get();
        entry = new Entry(fresh, now.plus(ttl));
        return fresh;
    }

    public void evict() {
        entry = null;
    }

    /** Evicts once the surrounding transaction has committed (at once when there is none). */
    public void evictAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evict();
                }
            });
        } else {
            evict();
        }
    }
}
