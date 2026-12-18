package com.project.quizmasterbackend.exceptions;

import java.util.LinkedHashMap;
import java.util.Map;

/** A business-rule validation failure tied to request fields; returned as 400 VALIDATION_FAILED with "fields". */
public class FieldValidationException extends RuntimeException {
    private final Map<String, String> fields;

    public FieldValidationException(String field, String message) {
        super(message);
        this.fields = Map.of(field, message);
    }

    /** Several fields at once (field path to message), e.g. every problem found in a site-content section. */
    public FieldValidationException(Map<String, String> fields) {
        super("Request has invalid fields");
        this.fields = new LinkedHashMap<>(fields);
    }

    public Map<String, String> getFields() {
        return fields;
    }
}
