package com.project.quizmasterbackend.support;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;

import java.util.Locale;

/** Small helpers shared by the list specifications. */
public final class SpecSupport {

    private SpecSupport() {
    }

    /** "%text%" in lower case with LIKE wildcards in the text escaped (escape character is a backslash). */
    public static String containsPattern(String text) {
        String escaped = text.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    public static Predicate containsIgnoreCase(CriteriaBuilder cb, Expression<String> expression, String pattern) {
        return cb.like(cb.lower(expression), pattern, '\\');
    }

    public static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
