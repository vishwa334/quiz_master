package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Closes the attempts nobody submitted: every running attempt whose deadline passed more than the grace period ago (default 30 s,
 * so a student's own last submit still wins) is submitted with reason AUTO_SERVER and marked like any other. Each attempt is
 * handled in its own transaction under its row lock, so several servers can run this at once and one bad attempt never blocks
 * the rest. The scheduled job ({@link com.project.quizmasterbackend.configurations.ExamAutoSubmitJob}) calls it; tests call it directly.
 */
@Component
public class ExamAutoSubmitter {

    private static final Logger log = LoggerFactory.getLogger(ExamAutoSubmitter.class);
    static final int PAGE = 100;
    static final int MAX_PAGES_PER_RUN = 10;

    private final QuizAttemptRepository attempts;
    private final ExamEngineService engine;
    private final Duration grace;

    public ExamAutoSubmitter(QuizAttemptRepository attempts, ExamEngineService engine,
                             @Value("${app.exam.auto-submit-grace:PT30S}") Duration grace) {
        this.attempts = attempts;
        this.engine = engine;
        this.grace = grace;
    }

    /** @return how many attempts were submitted */
    public int runOnce() {
        return runOnce(Instant.now());
    }

    public int runOnce(Instant now) {
        Instant cutoff = now.minus(grace);
        int done = 0;
        for (int page = 0; page < MAX_PAGES_PER_RUN; page++) {
            List<Long> ids = attempts.expiredRunningIds(cutoff, PageRequest.of(0, PAGE));
            int progressed = 0;
            for (Long id : ids) {
                try {
                    if (engine.autoSubmit(id, cutoff)) progressed++;
                } catch (RuntimeException e) {
                    log.error("Auto-submit of attempt {} failed: {}", id, e.getClass().getSimpleName());
                }
            }
            done += progressed;
            if (ids.size() < PAGE || progressed == 0) break;
        }
        return done;
    }
}
