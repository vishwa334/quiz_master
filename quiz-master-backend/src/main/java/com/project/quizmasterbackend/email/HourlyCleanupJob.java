package com.project.quizmasterbackend.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs every {@link HourlyTask} bean once an hour. With no tasks registered it does nothing. */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class HourlyCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(HourlyCleanupJob.class);

    private final ObjectProvider<HourlyTask> tasks;

    public HourlyCleanupJob(ObjectProvider<HourlyTask> tasks) {
        this.tasks = tasks;
    }

    @Scheduled(cron = "0 5 * * * *")
    public void run() {
        runAll();
    }

    /** Public so tests can drive it without a clock. @return number of tasks that finished without error */
    public int runAll() {
        int ok = 0;
        for (HourlyTask task : (Iterable<HourlyTask>) tasks.orderedStream()::iterator) {
            try {
                task.run();
                ok++;
            } catch (RuntimeException e) {
                log.error("Hourly task {} failed: {}", task.name(), e.getClass().getSimpleName());
            }
        }
        return ok;
    }
}
