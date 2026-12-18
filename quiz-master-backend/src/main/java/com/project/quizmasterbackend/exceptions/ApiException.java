package com.project.quizmasterbackend.exceptions;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * An expected failure with its own HTTP status and machine-readable error code (for example 409 ALREADY_CREATOR,
 * 404 CREATOR_UNAVAILABLE). Optional "data" is returned as error.data.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final Map<String, String> data;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    public ApiException(HttpStatus status, String code, String message, Map<String, String> data) {
        super(message);
        this.status = status;
        this.code = code;
        this.data = data;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public Map<String, String> data() {
        return data;
    }
}
