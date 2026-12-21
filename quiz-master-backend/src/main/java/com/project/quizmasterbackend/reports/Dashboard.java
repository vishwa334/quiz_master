package com.project.quizmasterbackend.reports;

import java.util.List;

/**
 * What a dashboard screen draws, in a generic shape: number cards, day-by-day charts and small tables. Dates are YYYY-MM-DD (India time);
 * money is in rupees with two decimals. {@code updatedAt} is when the numbers were worked out (they are kept for a few minutes).
 */
public record Dashboard(String type, String title, int days, String from, String to, String updatedAt, String updatedAtIst, boolean cached,
                        List<Metric> metrics, List<Series> series, List<Table> tables) {

    /** One number card. unit: COUNT, PERCENT or INR. hint: one plain sentence for the tooltip. */
    public record Metric(String key, String label, Object value, String unit, String hint) {
    }

    public record Point(String date, double value) {
    }

    /** One value per day, every day of the period present (zero where nothing happened). */
    public record Series(String key, String label, String unit, List<Point> points) {
    }

    public record Table(String key, String title, List<ReportColumn> columns, List<List<Object>> rows) {
    }

    public Dashboard withCached(boolean c) {
        return new Dashboard(type, title, days, from, to, updatedAt, updatedAtIst, c, metrics, series, tables);
    }
}
