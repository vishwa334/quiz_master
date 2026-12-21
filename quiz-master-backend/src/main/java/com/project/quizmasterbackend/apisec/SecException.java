package com.project.quizmasterbackend.apisec;

import com.project.quizmasterbackend.exceptions.ApiException;

import java.util.Map;

/**
 * A qm-sec/1 failure. It is an {@link ApiException}, so {@code GlobalExceptionHandler} answers it in the existing shape
 * {"error":{"code":..,"message":..,"data":{..}}} (data values are strings).
 */
public class SecException extends ApiException {

    private final SecCode secCode;
    private final int retryAfterSeconds;

    public SecException(SecCode code) {
        this(code, null);
    }

    public SecException(SecCode code, Map<String, String> data) {
        this(code, data, 0);
    }

    /** With a Retry-After value (seconds) for the answer; 0 means none. */
    public SecException(SecCode code, Map<String, String> data, int retryAfterSeconds) {
        super(code.status(), code.name(), code.message(), data);
        this.secCode = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public SecCode secCode() {
        return secCode;
    }

    /** Seconds for the Retry-After header, or 0 for none (SEC_RATE_LIMITED sets it). */
    public int retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
