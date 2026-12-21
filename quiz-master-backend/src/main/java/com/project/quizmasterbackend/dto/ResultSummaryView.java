package com.project.quizmasterbackend.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * The results of one quiz at a glance, over its evaluated and published attempts the caller may see (a teacher: their own students).
 * passRate is a percentage (null when the quiz has no pass marks); gradeDistribution is null when the quiz does not show grades.
 */
public record ResultSummaryView(long count, long published, long held, BigDecimal averageScore, BigDecimal averagePercentage,
                                BigDecimal highestScore, BigDecimal lowestScore, BigDecimal highestPercentage, BigDecimal lowestPercentage,
                                long passed, long failed, BigDecimal passRate, List<GradeCount> gradeDistribution,
                                Integer averageTimeSeconds) {

    public record GradeCount(String grade, long count) {
    }
}
