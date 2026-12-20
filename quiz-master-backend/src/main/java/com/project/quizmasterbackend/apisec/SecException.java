package com.project.quizmasterbackend.apisec;

import com.project.quizmasterbackend.exceptions.ApiException;

import java.util.Map;

/**
 * A qm-sec/1 failure. It is an {@link ApiException}, so {@code GlobalExceptionHandler} answers it in the existing shape
 * {"error":{"code":..,"message":..,"data":{..}}} (data values are strings).
 */
public class SecException extends ApiException {

    private final SecCode secCode;

    public SecException(SecCode code) {
        this(code, null);
    }

    public SecException(SecCode code, Map<String, String> data) {
        super(code.status(), code.name(), code.message(), data);
        this.secCode = code;
    }

    public SecCode secCode() {
        return secCode;
    }
}
