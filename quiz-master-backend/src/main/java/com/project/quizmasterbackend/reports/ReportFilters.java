package com.project.quizmasterbackend.reports;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.project.quizmasterbackend.exceptions.FieldValidationException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * The filters of a report. Every report uses the ones that make sense for it and ignores the rest (GET /api/reports says which).
 * Dates are YYYY-MM-DD in India time, both ends included. Whatever a filter asks for is always combined (AND) with the caller's scope,
 * so a filter can only narrow what the caller may see.
 */
public record ReportFilters(LocalDate from, LocalDate to, Long organisationId, Long departmentId, Long teacherId, Long quizId,
                            Long categoryId, String status, Long studentId, String gateway) {

    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    public static final ReportFilters NONE = new ReportFilters(null, null, null, null, null, null, null, null, null, null);

    public ReportFilters {
        status = blank(status);
        gateway = blank(gateway);
        if (from != null && to != null && to.isBefore(from)) throw new FieldValidationException("to", "must not be before the start date");
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim().toUpperCase(java.util.Locale.ROOT);
    }

    @JsonIgnore
    public Instant fromInstant() {
        return from == null ? null : from.atStartOfDay(IST).toInstant();
    }

    /** Exclusive end: the start of the day after {@code to}. */
    @JsonIgnore
    public Instant toExclusive() {
        return to == null ? null : to.plusDays(1).atStartOfDay(IST).toInstant();
    }

    /** One line for the top of a PDF or Excel sheet, for example "From 2026-12-01 to 2026-12-19, status PUBLISHED". */
    public String describe() {
        StringBuilder b = new StringBuilder();
        add(b, from != null, "From " + from);
        add(b, to != null, "to " + to);
        add(b, organisationId != null, "college " + organisationId);
        add(b, departmentId != null, "department " + departmentId);
        add(b, teacherId != null, "teacher " + teacherId);
        add(b, quizId != null, "quiz " + quizId);
        add(b, categoryId != null, "subject " + categoryId);
        add(b, status != null, "status " + status);
        add(b, studentId != null, "student " + studentId);
        add(b, gateway != null, "gateway " + gateway);
        return b.length() == 0 ? "No filters" : b.toString();
    }

    private static void add(StringBuilder b, boolean on, String text) {
        if (!on) return;
        if (b.length() > 0) b.append(text.startsWith("to ") ? " " : ", ");
        b.append(text);
    }
}
