package com.project.quizmasterbackend.dto;

import java.time.Instant;

/** One row of the template list. customised = an admin saved a version; false = the built-in text is in use. */
public record EmailTemplateItemView(String key, String label, String description, boolean critical, boolean customised,
                                    Integer version, Instant updatedAt, Long updatedBy) {
}
