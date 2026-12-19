package com.project.quizmasterbackend.configurations;

import com.project.quizmasterbackend.services.ExamAutoSubmitter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs the exam auto-submit every app.exam.auto-submit-interval (ISO-8601, default PT30S). Disabled with app.scheduling.enabled=false. */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class ExamAutoSubmitJob {

    private static final Logger log = LoggerFactory.getLogger(ExamAutoSubmitJob.class);

    private final ExamAutoSubmitter submitter;

    public ExamAutoSubmitJob(ExamAutoSubmitter submitter) {
        this.submitter = submitter;
    }

    // fixedDelay: the next run starts after this one ends, so runs never overlap inside one server.
    @Scheduled(fixedDelayString = "${app.exam.auto-submit-interval:PT30S}", initialDelayString = "${app.exam.auto-submit-interval:PT30S}")
    public void run() {
        try {
            int n = submitter.runOnce();
            if (n > 0) log.info("Exam auto-submit: {} attempt(s) closed", n);
        } catch (RuntimeException e) {
            log.error("Exam auto-submit run failed: {}", e.getClass().getSimpleName());
        }
    }
}
