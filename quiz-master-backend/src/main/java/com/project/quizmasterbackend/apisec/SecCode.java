package com.project.quizmasterbackend.apisec;

import org.springframework.http.HttpStatus;

/**
 * Error codes of qm-sec/1 (spec section 13). Messages are fixed and generic: they never name a key, a padding, a tag or the check that failed
 * beyond the code. The client-only codes (SEC_RESPONSE_UNVERIFIED, SEC_CLIENT_NOT_READY) are not here.
 */
public enum SecCode {
    SEC_ENVELOPE_INVALID(HttpStatus.BAD_REQUEST, "The secure request is not valid.", true),
    SEC_VERSION_UNSUPPORTED(HttpStatus.BAD_REQUEST, "This security version is not supported.", true),
    SEC_NOT_ENABLED(HttpStatus.BAD_REQUEST, "Secure requests are not switched on.", false),
    SEC_BODY_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "The request is too large.", true),
    SEC_REQUIRED(HttpStatus.valueOf(428), "This request must be sent securely.", true),
    SEC_STALE(HttpStatus.UNAUTHORIZED, "The request is too old or too new. Check the clock and try again.", true),
    SEC_DEVICE_NOT_REGISTERED(HttpStatus.FORBIDDEN, "This device is not registered.", true),
    SEC_SIGNATURE_INVALID(HttpStatus.UNAUTHORIZED, "The request could not be verified.", true),
    SEC_REPLAY(HttpStatus.CONFLICT, "This request was already received.", true),
    SEC_DECRYPT_FAILED(HttpStatus.BAD_REQUEST, "The request could not be read.", true),
    SEC_KEY_ROTATE(HttpStatus.valueOf(426), "The server keys changed. Reload the keys and try again.", true),
    SEC_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Please wait and try again.", true),
    SEC_DEVICE_LIMIT(HttpStatus.CONFLICT, "The limit of registered devices is reached.", false),
    SEC_REGISTRATION_INVALID(HttpStatus.BAD_REQUEST, "The device could not be registered.", false),
    SEC_CHALLENGE_INVALID(HttpStatus.BAD_REQUEST, "The registration challenge is not valid.", false),
    SEC_ACTIVATION_INVALID(HttpStatus.BAD_REQUEST, "The device could not be activated.", true),
    SEC_TICKET_INVALID(HttpStatus.FORBIDDEN, "The download ticket is not valid.", true),
    SEC_SETTING_WEAKER(HttpStatus.UNPROCESSABLE_ENTITY, "This setting is weaker than the server configuration and is not allowed.", true),
    IDEMPOTENCY_KEY_INVALID(HttpStatus.BAD_REQUEST, "The Idempotency-Key is not valid.", true),
    IDEMPOTENCY_IN_PROGRESS(HttpStatus.CONFLICT, "The first request with this key is still being processed.", true),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_ENTITY, "This Idempotency-Key was used for a different request.", true);

    private final HttpStatus status;
    private final String message;
    private final boolean sealed;

    SecCode(HttpStatus status, String message, boolean sealed) {
        this.status = status;
        this.message = message;
        this.sealed = sealed;
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }

    /** Whether the answer carries the server's seal (spec section 13, last column); the filter (16.6) decides per route for the "as route" codes. */
    public boolean sealed() {
        return sealed;
    }
}
