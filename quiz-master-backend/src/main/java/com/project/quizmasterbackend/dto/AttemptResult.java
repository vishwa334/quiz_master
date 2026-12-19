package com.project.quizmasterbackend.dto;

import java.math.BigDecimal;

/** The outcome of a PUBLISHED attempt (counts are null for results that were recorded before the exam engine existed). */
public record AttemptResult(BigDecimal score, BigDecimal maxScore, Boolean passed, Integer correct, Integer incorrect,
                            Integer attempted, Integer unattempted, Integer timeTakenSeconds) {
}
