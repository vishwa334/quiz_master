package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.email.HourlyTask;
import com.project.quizmasterbackend.repository.AuthTokenRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/** Hourly clean-up: one-time tokens that expired more than a day ago are deleted. */
@Component
public class AuthTokenCleanupTask implements HourlyTask {

    private final AuthTokenRepository tokens;

    public AuthTokenCleanupTask(AuthTokenRepository tokens) {
        this.tokens = tokens;
    }

    @Override
    public String name() {
        return "auth-token-cleanup";
    }

    @Override
    @Transactional
    public void run() {
        tokens.deleteExpiredBefore(Instant.now().minus(Duration.ofDays(1)));
    }
}
