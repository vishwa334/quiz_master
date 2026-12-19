package com.project.quizmasterbackend.support;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.GradeBand;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Grade scale rules (pure). A scale has 1 to 12 bands, each a grade of at most 5 characters (unique, ignoring case) and the
 * lowest percentage (0 to 100, at most 2 decimals) that earns it; the percentages strictly decrease and the last band starts at 0.
 * The grade of a result is the first band whose minimum is at or below the result's percentage (rounded to 2 decimals).
 */
public final class GradeRules {

    public static final int MAX_BANDS = 12;
    public static final int MAX_GRADE_LENGTH = 5;

    /** The scale used until an organisation changes its own: A+ from 90, A 80, B 70, C 60, D 50, F below. */
    public static final List<GradeBand> DEFAULT_BANDS = List.of(
            band("A+", 90), band("A", 80), band("B", 70), band("C", 60), band("D", 50), band("F", 0));

    private GradeRules() {
    }

    private static GradeBand band(String grade, int min) {
        return new GradeBand(grade, BigDecimal.valueOf(min));
    }

    /** Cleaned bands (trimmed grades, 2-decimal minimums), or a 400 VALIDATION_FAILED listing every problem as bands[i].grade / bands[i].minPercent. */
    public static List<GradeBand> require(List<GradeBand> bands) {
        Map<String, String> err = new LinkedHashMap<>();
        if (bands == null || bands.isEmpty()) {
            throw new FieldValidationException("bands", "Add at least one grade");
        }
        if (bands.size() > MAX_BANDS) {
            throw new FieldValidationException("bands", "A scale has at most " + MAX_BANDS + " grades");
        }
        List<GradeBand> clean = new ArrayList<>(bands.size());
        Set<String> seen = new HashSet<>();
        BigDecimal previous = null;
        for (int i = 0; i < bands.size(); i++) {
            GradeBand b = bands.get(i);
            String grade = b == null || b.grade() == null ? "" : b.grade().trim();
            if (grade.isEmpty()) err.put("bands[" + i + "].grade", "Enter the grade");
            else if (grade.length() > MAX_GRADE_LENGTH) err.put("bands[" + i + "].grade", "A grade has at most " + MAX_GRADE_LENGTH + " characters");
            else if (!seen.add(grade.toLowerCase(Locale.ROOT))) err.put("bands[" + i + "].grade", "Each grade can be used once");
            BigDecimal min = b == null ? null : b.minPercent();
            if (min == null) {
                err.put("bands[" + i + "].minPercent", "Enter the lowest percentage for this grade");
            } else if (min.signum() < 0 || min.compareTo(BigDecimal.valueOf(100)) > 0 || min.stripTrailingZeros().scale() > 2) {
                err.put("bands[" + i + "].minPercent", "Use a percentage from 0 to 100 with at most 2 decimals");
            } else {
                if (previous != null && min.compareTo(previous) >= 0) {
                    err.put("bands[" + i + "].minPercent", "Each grade must start lower than the one above it");
                }
                previous = min;
                if (i == bands.size() - 1 && min.signum() != 0) {
                    err.put("bands[" + i + "].minPercent", "The last grade must start at 0 so every result has a grade");
                }
            }
            clean.add(new GradeBand(grade, min == null ? null : min.setScale(2, RoundingMode.HALF_UP)));
        }
        if (!err.isEmpty()) throw new FieldValidationException(err);
        return clean;
    }

    /** score / max in percent, 2 decimals, between 0 and 100. 0 when the quiz has no marks. */
    public static BigDecimal percentage(BigDecimal score, BigDecimal max) {
        if (max == null || max.signum() <= 0) return BigDecimal.ZERO.setScale(2);
        BigDecimal s = score == null ? BigDecimal.ZERO : score;
        BigDecimal p = s.multiply(BigDecimal.valueOf(100)).divide(max, 2, RoundingMode.HALF_UP);
        if (p.signum() < 0) return BigDecimal.ZERO.setScale(2);
        return p.compareTo(BigDecimal.valueOf(100)) > 0 ? BigDecimal.valueOf(100).setScale(2) : p;
    }

    /** The grade of a percentage on the scale (bands sorted from the highest minimum down), or null when the quiz has no marks. */
    public static String gradeOf(List<GradeBand> bands, BigDecimal percentage, BigDecimal max) {
        if (max == null || max.signum() <= 0 || percentage == null || bands == null) return null;
        for (GradeBand b : bands) {
            if (b.minPercent().compareTo(percentage) <= 0) return b.grade();
        }
        return bands.isEmpty() ? null : bands.get(bands.size() - 1).grade();
    }
}
