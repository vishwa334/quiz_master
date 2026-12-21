package com.project.quizmasterbackend.exceptions;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/** Single error shape for every failed API call: {"error":{"code":..,"message":..,"fields":{..}}}. */
public record ApiError(Body error) {

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record Body(String code, String message, Map<String, String> fields, Map<String, String> data) {
    }

    public static ApiError of(String code, String message) {
        return new ApiError(new Body(code, message, null, null));
    }

    /** "data" carries machine-readable extras of a specific error, for example nextChangeAt of SLUG_CHANGE_TOO_SOON. */
    public static ApiError withData(String code, String message, Map<String, String> data) {
        return new ApiError(new Body(code, message, null, data));
    }

    public static ApiError of(String code, String message, Map<String, String> fields) {
        return new ApiError(new Body(code, message, fields, null));
    }
}
