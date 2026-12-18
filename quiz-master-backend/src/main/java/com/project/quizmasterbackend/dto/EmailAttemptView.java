package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.email.AttemptOutcome;
import com.project.quizmasterbackend.email.EmailAttempt;

import java.time.Instant;

public record EmailAttemptView(int attemptNo, String provider, Instant startedAt, Instant finishedAt,
                               AttemptOutcome outcome, String error) {

    public static EmailAttemptView from(EmailAttempt a) {
        return new EmailAttemptView(a.getAttemptNo(), a.getProvider(), a.getStartedAt(), a.getFinishedAt(), a.getOutcome(), a.getError());
    }
}
