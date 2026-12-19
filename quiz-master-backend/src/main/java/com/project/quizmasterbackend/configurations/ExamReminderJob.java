package com.project.quizmasterbackend.configurations;

import com.project.quizmasterbackend.services.ExamReminderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Queues the exam reminders every app.exam.reminder-interval (ISO-8601, default PT5M). Disabled with app.scheduling.enabled=false. */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class ExamReminderJob {

    private static final Logger log = LoggerFactory.getLogger(ExamReminderJob.class);

    private final ExamReminderService reminders;

    public ExamReminderJob(ExamReminderService reminders) {
        this.reminders = reminders;
    }

    // fixedDelay: the next run starts after this one ends, so runs never overlap inside one server.
    @Scheduled(fixedDelayString = "${app.exam.reminder-interval:PT5M}", initialDelayString = "${app.exam.reminder-interval:PT5M}")
    public void run() {
        try {
            int n = reminders.runOnce();
            if (n > 0) log.info("Exam reminders: {} email(s) queued", n);
        } catch (RuntimeException e) {
            log.error("Exam reminder run failed: {}", e.getClass().getSimpleName());
        }
    }
}
