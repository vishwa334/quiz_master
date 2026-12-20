package com.project.quizmasterbackend.apisec;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Logging, counters and alerts of the filter (spec 15). Every refused or, in report-only, would-be refused call writes exactly one line
 * {@code QMSEC event=fail code=.. group=.. mode=.. enforced=.. user=.. ckid=.. method=.. route=.. rid=..}: never a body, key, nonce, signature, ticket,
 * challenge, token or query value. The counter {@code qmsec_failures_total{code,group,mode,enforced}} is kept when Micrometer is present, and a
 * sliding window raises {@code QMSEC_ALERT} lines for the codes of an attack (SIGNATURE_INVALID, REPLAY, DECRYPT_FAILED: 20 in 5 minutes overall or 5 from one person).
 */
@Component
public class QmSecAlerts {

    private static final Logger log = LoggerFactory.getLogger(QmSecAlerts.class);
    static final long WINDOW_MILLIS = 5 * 60_000L;
    static final int OVERALL_LIMIT = 20;
    static final int PER_USER_LIMIT = 5;

    private final ObjectProvider<MeterRegistry> registry;
    private final Clock clock;
    private final Deque<Long> overall = new ArrayDeque<>();
    private final Map<Long, Deque<Long>> perUser = new HashMap<>();
    private long lastOverallAlert;
    private final Map<Long, Long> lastUserAlert = new HashMap<>();

    public QmSecAlerts(ObjectProvider<MeterRegistry> registry, Clock apiSecurityClock) {
        this.registry = registry;
        this.clock = apiSecurityClock;
    }

    /** One failure; {@code user} -1 when unknown, {@code ckid}/{@code rid} null for "-". */
    public void failure(SecCode code, int group, boolean enforcedMode, boolean refused, long user, String ckid, String method, String route, String rid) {
        log.warn("QMSEC event=fail code={} group={} mode={} enforced={} user={} ckid={} method={} route={} rid={}", code.name(), group,
                enforcedMode ? "enforce" : "report-only", refused, user < 0 ? "-" : Long.toString(user), ckid == null ? "-" : ckid, method == null ? "-" : method,
                route == null ? "-" : route, rid == null ? "-" : rid);
        MeterRegistry meters = registry.getIfAvailable();
        if (meters != null) {
            meters.counter("qmsec_failures_total", "code", code.name(), "group", Integer.toString(group), "mode", enforcedMode ? "enforce" : "report-only",
                    "enforced", Boolean.toString(refused)).increment();
        }
        if (code == SecCode.SEC_SIGNATURE_INVALID || code == SecCode.SEC_REPLAY || code == SecCode.SEC_DECRYPT_FAILED) window(user);
    }

    private synchronized void window(long user) {
        long now = clock.millis();
        trim(overall, now);
        overall.addLast(now);
        if (overall.size() >= OVERALL_LIMIT && now - lastOverallAlert > WINDOW_MILLIS) {
            lastOverallAlert = now;
            log.error("QMSEC_ALERT scope=overall count={} windowSeconds={}", overall.size(), WINDOW_MILLIS / 1000);
        }
        if (user >= 0) {
            Deque<Long> d = perUser.computeIfAbsent(user, k -> new ArrayDeque<>());
            trim(d, now);
            d.addLast(now);
            if (d.size() >= PER_USER_LIMIT && now - lastUserAlert.getOrDefault(user, 0L) > WINDOW_MILLIS) {
                lastUserAlert.put(user, now);
                log.error("QMSEC_ALERT scope=user user={} count={} windowSeconds={}", user, d.size(), WINDOW_MILLIS / 1000);
            }
            if (perUser.size() > 10_000) perUser.clear();
        }
    }

    private static void trim(Deque<Long> d, long now) {
        while (!d.isEmpty() && now - d.peekFirst() > WINDOW_MILLIS) d.removeFirst();
    }
}
