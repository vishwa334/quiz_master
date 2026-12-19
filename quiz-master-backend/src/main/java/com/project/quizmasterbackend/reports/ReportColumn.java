package com.project.quizmasterbackend.reports;

/** One column of a report: key (stable, for the API), label (for people) and the type of its values (decides formatting in Excel and PDF). */
public record ReportColumn(String key, String label, Type type) {

    public enum Type {
        TEXT, INT, DECIMAL, PERCENT, MONEY, DATE, DATETIME
    }

    public static ReportColumn text(String key, String label) {
        return new ReportColumn(key, label, Type.TEXT);
    }

    public static ReportColumn of(String key, String label, Type type) {
        return new ReportColumn(key, label, type);
    }
}
