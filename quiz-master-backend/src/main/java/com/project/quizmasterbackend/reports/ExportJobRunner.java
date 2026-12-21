package com.project.quizmasterbackend.reports;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Looks for queued exports every app.exports.poll-interval (ISO-8601, default PT10S). Disabled with app.scheduling.enabled=false. */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class ExportJobRunner {

    private static final Logger log = LoggerFactory.getLogger(ExportJobRunner.class);

    private final ExportJobService jobs;

    public ExportJobRunner(ExportJobService jobs) {
        this.jobs = jobs;
    }

    // fixedDelay: the next run starts after this one ends, so runs never overlap inside one server.
    @Scheduled(fixedDelayString = "${app.exports.poll-interval:PT10S}", initialDelayString = "${app.exports.poll-interval:PT10S}")
    public void run() {
        try {
            int n = jobs.runOnce();
            if (n > 0) log.info("Export jobs: {} taken", n);
        } catch (RuntimeException e) {
            log.error("Export job run failed: {}", e.getClass().getSimpleName());
        }
    }
}
