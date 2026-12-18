package com.project.quizmasterbackend.dto;

import java.time.Instant;

/** The exam window of a public quiz. state: UPCOMING before startsAt, CLOSED after endsAt, otherwise OPEN (no window = OPEN). */
public record PublicQuizWindow(Instant startsAt, Instant endsAt, State state) {

    public enum State {
        UPCOMING, OPEN, CLOSED
    }
}
