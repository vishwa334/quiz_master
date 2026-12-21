package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** reason (INVALID, RESERVED, TAKEN, CURRENT) and message are only present when the link is not available. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SlugAvailabilityView(boolean available, String reason, String message) {
}
