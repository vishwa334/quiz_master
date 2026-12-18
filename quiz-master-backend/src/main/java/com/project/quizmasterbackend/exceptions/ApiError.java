package com.project.quizmasterbackend.exceptions;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/** Single error shape for every failed API call: {"error":{"code":..,"message":..,"fields":{..}}}. */
public record ApiError(Body error) {

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record Body(String code, String message, Map<String, String> fields) {
    }

    public static ApiError of(String code, String message) {
        return new ApiError(new Body(code, message, null));
    }

    public static ApiError of(String code, String message, Map<String, String> fields) {
        return new ApiError(new Body(code, message, fields));
    }
}
