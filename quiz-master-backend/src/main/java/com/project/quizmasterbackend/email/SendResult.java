package com.project.quizmasterbackend.email;

/**
 * Result of one send attempt. ok=false and retryable=true: try again later; ok=false and retryable=false: give up.
 * The error text is stored and shown to admins, so it must never contain keys, passwords or email bodies.
 */
public record SendResult(boolean ok, boolean retryable, String messageId, String error) {

    public static SendResult success(String messageId) {
        return new SendResult(true, false, messageId, null);
    }

    public static SendResult retryable(String error) {
        return new SendResult(false, true, null, error);
    }

    public static SendResult permanent(String error) {
        return new SendResult(false, false, null, error);
    }

    public AttemptOutcome outcome() {
        return ok ? AttemptOutcome.SUCCESS : retryable ? AttemptOutcome.RETRYABLE : AttemptOutcome.PERMANENT;
    }
}
