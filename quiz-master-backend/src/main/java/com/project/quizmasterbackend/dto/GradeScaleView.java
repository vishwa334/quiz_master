package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.GradeBand;

import java.time.Instant;
import java.util.List;

/** The grade scale in force: bands sorted from the highest minimum down. usingDefault: the organisation has not changed it (the platform default applies). */
public record GradeScaleView(List<GradeBand> bands, boolean usingDefault, Instant updatedAt, Long updatedBy) {
}
