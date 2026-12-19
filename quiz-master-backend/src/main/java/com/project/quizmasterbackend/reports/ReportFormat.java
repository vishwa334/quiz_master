package com.project.quizmasterbackend.reports;

import com.project.quizmasterbackend.exceptions.FieldValidationException;

import java.io.OutputStream;
import java.util.Locale;

/** The file types a report can be exported as. */
public enum ReportFormat {
    CSV("text/csv; charset=UTF-8", "csv", "CSV"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx", "Excel"),
    PDF("application/pdf", "pdf", "PDF");

    private final String contentType;
    private final String extension;
    private final String label;

    ReportFormat(String contentType, String extension, String label) {
        this.contentType = contentType;
        this.extension = extension;
        this.label = label;
    }

    public String contentType() {
        return contentType;
    }

    public String extension() {
        return extension;
    }

    /** For people: "CSV", "Excel", "PDF". */
    public String label() {
        return label;
    }

    public ReportWriter open(OutputStream out) {
        return switch (this) {
            case CSV -> new CsvReportWriter(out);
            case XLSX -> new XlsxReportWriter(out);
            case PDF -> new PdfReportWriter(out);
        };
    }

    /** "csv", "xlsx" (also "excel") or "pdf", any case; anything else is a 400. */
    public static ReportFormat parse(String s) {
        String v = s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
        return switch (v) {
            case "csv" -> CSV;
            case "xlsx", "excel" -> XLSX;
            case "pdf" -> PDF;
            default -> throw new FieldValidationException("format", "Use csv, xlsx or pdf");
        };
    }
}
