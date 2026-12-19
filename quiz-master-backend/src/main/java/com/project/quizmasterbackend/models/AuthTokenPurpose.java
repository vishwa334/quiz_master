package com.project.quizmasterbackend.models;

import java.time.Duration;

/** What a one-time email link is for, and how long it works (reset 60 minutes, verification 72 hours). */
public enum AuthTokenPurpose {
    PASSWORD_RESET(Duration.ofMinutes(60), "60 minutes"),
    EMAIL_VERIFY(Duration.ofHours(72), "72 hours"),
    EMAIL_CHANGE(Duration.ofHours(72), "72 hours");

    private final Duration validFor;
    private final String validForText;

    AuthTokenPurpose(Duration validFor, String validForText) {
        this.validFor = validFor;
        this.validForText = validForText;
    }

    public Duration validFor() {
        return validFor;
    }

    /** For email text, for example "60 minutes". */
    public String validForText() {
        return validForText;
    }
}
