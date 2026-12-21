package com.project.quizmasterbackend.apisec;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class FailureGuardAndAlertsTest {

    /** A clock the test moves by hand. */
    static final class Manual extends Clock {
        final AtomicLong now = new AtomicLong(1_800_000_000_000L);
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(now.get()); }
        @Override public long millis() { return now.get(); }
    }

    @Test
    void thirtyRefusalsInFiveMinutesBlockOnePersonForFiveMinutes() {
        Manual clock = new Manual();
        FailureGuard g = new FailureGuard(clock);
        for (int i = 0; i < 29; i++) g.refused(7);
        assertThat(g.blockedSeconds(7)).isZero();
        g.refused(7);
        assertThat(g.blockedSeconds(7)).isBetween(299, 300);
        assertThat(g.blockedSeconds(8)).isZero();
        clock.now.addAndGet(301_000);
        assertThat(g.blockedSeconds(7)).isZero();
        for (int i = 0; i < 29; i++) {                                             // slow failures do not add up
            g.refused(9);
            clock.now.addAndGet(20_000);
        }
        assertThat(g.blockedSeconds(9)).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void oneLogLineWithTheDocumentedFieldsAndACounterAndAnAlertAtTheThreshold() {
        Logger logger = (Logger) org.slf4j.LoggerFactory.getLogger(QmSecAlerts.class);
        ListAppender<ILoggingEvent> list = new ListAppender<>();
        list.start();
        logger.addAppender(list);
        try {
            MeterRegistry meters = new SimpleMeterRegistry();
            ObjectProvider<MeterRegistry> provider = org.mockito.Mockito.mock(ObjectProvider.class);
            org.mockito.Mockito.when(provider.getIfAvailable()).thenReturn(meters);
            QmSecAlerts alerts = new QmSecAlerts(provider, new Manual());
            alerts.failure(SecCode.SEC_REPLAY, 1, true, true, 42, "dev-sig-AAAAAAAAAAAAAAAAAAAAAA", "PUT", "/api/attempts/*/answers/*", "3f1c2a4e-8b7d-4c3e-9a2b-1d2e3f405162");
            assertThat(list.list.get(0).getFormattedMessage()).isEqualTo("QMSEC event=fail code=SEC_REPLAY group=1 mode=enforce enforced=true user=42 "
                    + "ckid=dev-sig-AAAAAAAAAAAAAAAAAAAAAA method=PUT route=/api/attempts/*/answers/* rid=3f1c2a4e-8b7d-4c3e-9a2b-1d2e3f405162");
            alerts.failure(SecCode.SEC_REQUIRED, 2, false, false, -1, null, null, null, null);
            assertThat(list.list.get(1).getFormattedMessage()).isEqualTo("QMSEC event=fail code=SEC_REQUIRED group=2 mode=report-only enforced=false user=- ckid=- method=- route=- rid=-");
            assertThat(meters.get("qmsec_failures_total").tag("code", "SEC_REPLAY").tag("group", "1").tag("mode", "enforce").tag("enforced", "true").counter().count()).isEqualTo(1.0);
            for (int i = 0; i < 6; i++) alerts.failure(SecCode.SEC_SIGNATURE_INVALID, 1, true, true, 5, null, "POST", "/x", null);
            assertThat(list.list.stream().map(ILoggingEvent::getFormattedMessage)).anyMatch(m -> m.startsWith("QMSEC_ALERT scope=user user=5"));
        } finally {
            logger.detachAppender(list);
        }
    }
}
