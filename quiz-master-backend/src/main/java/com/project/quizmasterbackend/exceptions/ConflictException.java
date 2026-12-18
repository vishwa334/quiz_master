package com.project.quizmasterbackend.exceptions;

public class ConflictException extends RuntimeException {

    /** Machine-readable reason, used by bulk actions to tell the caller why one item failed. The HTTP code stays CONFLICT. */
    private final String reason;

    public ConflictException(String message) {
        this(message, "CONFLICT");
    }

    public ConflictException(String message, String reason) {
        super(message);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
