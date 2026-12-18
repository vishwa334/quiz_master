package com.project.quizmasterbackend.exceptions;

/** 410: the thing existed but is permanently gone (for example a one-time credentials file). Carries its own error code. */
public class GoneException extends RuntimeException {

    private final String code;

    public GoneException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
