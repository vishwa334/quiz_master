package com.project.quizmasterbackend.reports;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Writes one report to a stream, row by row, so nothing but a small window of rows is ever held in memory. Call begin, row (many times), finish. */
public interface ReportWriter {

    DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT);
    DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);

    /** @param filtersLine a plain sentence of the filters used (printed on Excel and PDF). */
    void begin(String title, String filtersLine, List<ReportColumn> columns) throws IOException;

    void row(List<Object> values) throws IOException;

    /** Writes the end of the file and flushes. Does not close the stream. */
    void finish() throws IOException;

    /** The text of a value as people read it: dates as YYYY-MM-DD, numbers with two decimals where the column says so. */
    static String text(Object v, ReportColumn.Type type) {
        if (v == null) return "";
        if (v instanceof LocalDateTime t) return DATE_TIME.format(t);
        if (v instanceof LocalDate d) return DATE.format(d);
        if (v instanceof BigDecimal b) return type == ReportColumn.Type.INT ? b.toBigInteger().toString() : b.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        return String.valueOf(v);
    }
}
