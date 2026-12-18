package com.project.quizmasterbackend.email;

import java.time.Instant;

/** A snapshot of a claimed outbox row, used to send outside the database transaction. */
public record ClaimedEmail(long id, int attemptNo, String toAddress, String toName, String subject,
                           String bodyText, String bodyHtml, Instant claimedAt) {

    @Override
    public String toString() {
        return "ClaimedEmail[id=" + id + ", attempt=" + attemptNo + "]";
    }
}
