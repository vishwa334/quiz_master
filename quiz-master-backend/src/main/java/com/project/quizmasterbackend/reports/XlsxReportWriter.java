package com.project.quizmasterbackend.reports;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Excel (.xlsx) written with POI's streaming workbook: only the last 100 rows are held in memory, the rest goes to a temporary file that is
 * removed at the end. Styled header, frozen header row, sensible column widths, dates as real dates, numbers as numbers. Text is always stored
 * as text (a value starting with = is shown, never run).
 */
final class XlsxReportWriter implements ReportWriter {

    private static final int MAX_CELL = 32_000;

    private final OutputStream out;
    private SXSSFWorkbook book;
    private Sheet sheet;
    private List<ReportColumn> columns;
    private CellStyle dateStyle;
    private CellStyle dateTimeStyle;
    private CellStyle decimalStyle;
    private CellStyle intStyle;
    private int next;

    XlsxReportWriter(OutputStream out) {
        this.out = out;
    }

    @Override
    public void begin(String title, String filtersLine, List<ReportColumn> columns) {
        this.columns = columns;
        book = new SXSSFWorkbook(100);
        book.setCompressTempFiles(true);
        sheet = book.createSheet(WorkbookUtil.createSafeSheetName(title));
        var helper = book.getCreationHelper();
        var formats = book.createDataFormat();

        dateStyle = book.createCellStyle();
        dateStyle.setDataFormat(formats.getFormat("yyyy-mm-dd"));
        dateStyle.setAlignment(HorizontalAlignment.LEFT);
        dateTimeStyle = book.createCellStyle();
        dateTimeStyle.setDataFormat(formats.getFormat("yyyy-mm-dd hh:mm"));
        dateTimeStyle.setAlignment(HorizontalAlignment.LEFT);
        decimalStyle = book.createCellStyle();
        decimalStyle.setDataFormat(formats.getFormat("0.00"));
        intStyle = book.createCellStyle();
        intStyle.setDataFormat(formats.getFormat("0"));

        Font bold = book.createFont();
        bold.setBold(true);
        bold.setColor(IndexedColors.WHITE.getIndex());
        CellStyle head = book.createCellStyle();
        head.setFont(bold);
        head.setFillForegroundColor(IndexedColors.INDIGO.getIndex());
        head.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        head.setBorderBottom(BorderStyle.THIN);
        head.setWrapText(true);

        Row header = sheet.createRow(0);
        header.setHeightInPoints(30);
        for (int i = 0; i < columns.size(); i++) {
            Cell c = header.createCell(i);
            c.setCellValue(columns.get(i).label());
            c.setCellStyle(head);
            sheet.setColumnWidth(i, width(columns.get(i)) * 256);
        }
        sheet.createFreezePane(0, 1);
        next = 1;
    }

    private static int width(ReportColumn c) {
        int base = switch (c.type()) {
            case DATETIME -> 18;
            case DATE -> 12;
            case INT, DECIMAL, PERCENT, MONEY -> 12;
            case TEXT -> 26;
        };
        return Math.min(60, Math.max(base, c.label().length() + 3));
    }

    @Override
    public void row(List<Object> values) {
        Row r = sheet.createRow(next++);
        for (int i = 0; i < columns.size(); i++) {
            Object v = values.get(i);
            if (v == null) continue;
            Cell c = r.createCell(i);
            if (v instanceof LocalDateTime t) {
                c.setCellValue(t);
                c.setCellStyle(dateTimeStyle);
            } else if (v instanceof LocalDate d) {
                c.setCellValue(d);
                c.setCellStyle(dateStyle);
            } else if (v instanceof BigDecimal b) {
                c.setCellValue(b.doubleValue());
                c.setCellStyle(columns.get(i).type() == ReportColumn.Type.INT ? intStyle : decimalStyle);
            } else if (v instanceof Number n) {
                c.setCellValue(n.doubleValue());
                c.setCellStyle(intStyle);
            } else {
                String s = String.valueOf(v);
                c.setCellValue(s.length() > MAX_CELL ? s.substring(0, MAX_CELL) : s);
            }
        }
    }

    @Override
    public void finish() throws IOException {
        try {
            book.write(out);
            out.flush();
        } finally {
            book.dispose();
            book.close();
        }
    }
}
