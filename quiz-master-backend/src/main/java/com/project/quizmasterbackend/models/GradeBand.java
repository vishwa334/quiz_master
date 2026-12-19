package com.project.quizmasterbackend.models;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/** One line of a grade scale: the grade letter and the lowest percentage that earns it. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GradeBand(String grade, BigDecimal minPercent) {
}
