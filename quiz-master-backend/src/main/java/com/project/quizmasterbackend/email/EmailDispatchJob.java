package com.project.quizmasterbackend.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Polls the outbox every app.mail.poll-interval (default 30 s). Disabled with app.scheduling.enabled=false. */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class EmailDispatchJob {

    private static final Logger log = LoggerFactory.getLogger(EmailDispatchJob.class);

    private final EmailDispatcher dispatcher;

    public EmailDispatchJob(EmailDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    // fixedDelay: the next run starts after this one ends, so runs never overlap inside one server.
    @Scheduled(fixedDelayString = "${app.mail.poll-interval:PT30S}", initialDelayString = "${app.mail.poll-interval:PT30S}")
    public void run() {
        try {
            int n = dispatcher.runOnce();
            if (n > 0) log.info("Email dispatch: {} email(s) processed", n);
        } catch (RuntimeException e) {
            log.error("Email dispatch run failed: {}", e.getClass().getSimpleName());
        }
    }
}
