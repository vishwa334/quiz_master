package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.GradeBand;

import java.util.List;

/** A new grade scale (replaces the old one). The rules are in GradeRules. */
public record GradeScaleRequest(List<GradeBand> bands) {
}
