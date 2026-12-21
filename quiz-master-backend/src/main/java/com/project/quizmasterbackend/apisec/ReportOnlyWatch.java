package com.project.quizmasterbackend.apisec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Report-only must end (spec 12.5, D10, TM-5). While a group is report-only (effective mode, switch on), a daily check logs
 * {@code QMSEC_REPORT_ONLY_ENDING} (warning) from 7 days before {@code security.api.report-only-until}, and {@code QMSEC_REPORT_ONLY_OVERDUE} (error)
 * every day after it. After the date the groups STAY report-only (fail open, owner decision 2026-12-20): nothing is switched to enforce by this
 * class. The alert goes to the log and to the security audit log; the sink that pages a person is wired in 16.11.
 */
@Component
public class ReportOnlyWatch {

    private static final Logger log = LoggerFactory.getLogger(ReportOnlyWatch.class);

    public enum State { NOT_APPLICABLE, OK, ENDING, OVERDUE }

    static final int WARN_DAYS = 7;

    private final QmSecProperties config;
    private final SecuritySettings settings;
    private final SecurityAuditLog audit;
    private final Clock clock;

    public ReportOnlyWatch(QmSecProperties config, SecuritySettings settings, SecurityAuditLog audit, Clock clock) {
        this.config = config;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
    }

    /** Daily at 06:05 UTC. */
    @Scheduled(cron = "0 5 6 * * *", zone = "UTC")
    public void daily() {
        check(LocalDate.now(clock));
    }

    /** Also once at start-up, so a restart on an overdue platform is not silent. */
    @EventListener(ApplicationReadyEvent.class)
    public void atStartup() {
        check(LocalDate.now(clock));
    }

    /** Evaluates and reports; returns the state for tests. */
    public State check(LocalDate today) {
        if (!config.enabled()) return State.NOT_APPLICABLE;
        SecuritySettings.Effective eff = settings.effective();
        boolean g1 = QmSecProperties.REPORT_ONLY.equals(eff.modeGroup1()), g2 = QmSecProperties.REPORT_ONLY.equals(eff.modeGroup2());
        if (!g1 && !g2) return State.NOT_APPLICABLE;
        LocalDate until = config.reportOnlyUntilDate();
        String groups = (g1 ? "group1" : "") + (g1 && g2 ? "," : "") + (g2 ? "group2" : "");
        if (until == null) {
            log.error("QMSEC_REPORT_ONLY_OVERDUE groups={} until=none: report-only has no end date; set security.api.report-only-until or switch the groups to enforce", groups);
            audit.recordIndependent(SecurityAuditLog.Entry.of(SecurityAuditLog.REPORT_ONLY_OVERDUE).detail("groups=" + groups + " until=none"));
            return State.OVERDUE;
        }
        if (today.isAfter(until)) {
            long days = ChronoUnit.DAYS.between(until, today);
            log.error("QMSEC_REPORT_ONLY_OVERDUE groups={} until={} daysOverdue={}: report-only has passed its end date and stays report-only (fail open); "
                    + "switch the groups to enforce or set a new end date", groups, until, days);
            audit.recordIndependent(SecurityAuditLog.Entry.of(SecurityAuditLog.REPORT_ONLY_OVERDUE).detail("groups=" + groups + " until=" + until + " daysOverdue=" + days));
            return State.OVERDUE;
        }
        long left = ChronoUnit.DAYS.between(today, until);
        if (left <= WARN_DAYS) {
            log.warn("QMSEC_REPORT_ONLY_ENDING groups={} until={} daysLeft={}: switch the groups to enforce or set a new end date", groups, until, left);
            audit.recordIndependent(SecurityAuditLog.Entry.of(SecurityAuditLog.REPORT_ONLY_ENDING).detail("groups=" + groups + " until=" + until + " daysLeft=" + left));
            return State.ENDING;
        }
        return State.OK;
    }
}
