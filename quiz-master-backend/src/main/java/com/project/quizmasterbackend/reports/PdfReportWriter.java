package com.project.quizmasterbackend.reports;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import com.project.quizmasterbackend.pdf.PdfFonts;

import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.util.List;

/**
 * PDF: landscape A4, the title, the filters used, the time it was made (India time) and "Page n" on every page; the table repeats its header
 * on each page and is handed to the document in chunks, so a long report is never built whole in memory. Text is drawn with Noto Sans and, per
 * character, Noto Sans Devanagari (see {@link PdfFonts}), so Latin and Hindi both print; a character no font has prints as "?".
 */
final class PdfReportWriter implements ReportWriter {

    private static final int CHUNK = 200;
    private static final int MAX_TEXT = 90;
    private static final Color INDIGO = new Color(0x43, 0x38, 0xCA);
    private static final Color STRIPE = new Color(0xF3, 0xF4, 0xF6);
    private static final Color MUTED = new Color(0x6B, 0x72, 0x80);
    private static final Color INK = new Color(0x1F, 0x29, 0x37);
    private static final PdfFonts.Style SMALL = PdfFonts.style(8, false, MUTED);

    private final OutputStream out;
    private Document doc;
    private PdfWriter writer;
    private PdfPTable table;
    private List<ReportColumn> columns;
    private PdfFonts.Style body;
    private PdfFonts.Context fonts;
    private int rows;
    private int pending;

    PdfReportWriter(OutputStream out) {
        this.out = out;
    }

    @Override
    public void begin(String title, String filtersLine, List<ReportColumn> columns) throws IOException {
        this.columns = columns;
        try {
            doc = new Document(PageSize.A4.rotate(), 28, 28, 32, 36);
            writer = PdfWriter.getInstance(doc, out);
            fonts = PdfFonts.context(writer);
            writer.setPageEvent(new PageNumbers());
            doc.open();
            doc.add(new Paragraph(PdfFonts.style(16, true, INDIGO).phrase(safe(title), fonts)));
            doc.add(new Paragraph(SMALL.phrase(safe(filtersLine), fonts)));
            doc.add(new Paragraph(SMALL.phrase("Generated " + ReportWriter.DATE_TIME.format(LocalDateTime.now(ReportFilters.IST)) + " IST")));
            doc.add(new Paragraph(SMALL.phrase(" ")));

            float[] widths = new float[columns.size()];
            for (int i = 0; i < widths.length; i++) {
                widths[i] = switch (columns.get(i).type()) {
                    case TEXT -> 2.2f;
                    case DATETIME -> 1.7f;
                    default -> 1.1f;
                };
            }
            table = new PdfPTable(widths.length);
            table.setWidthPercentage(100);
            table.setWidths(widths);
            table.setHeaderRows(1);
            table.setSplitLate(false);
            PdfFonts.Style head = PdfFonts.style(7, true, Color.WHITE);
            for (ReportColumn c : columns) {
                PdfPCell cell = new PdfPCell(head.phrase(safe(c.label()), fonts));
                cell.setBackgroundColor(INDIGO);
                cell.setPadding(3);
                table.addCell(cell);
            }
            body = PdfFonts.style(7, false, INK);
            table.setComplete(false);
        } catch (DocumentException e) {
            throw new IOException("Could not start the PDF", e);
        }
    }

    @Override
    public void row(List<Object> values) throws IOException {
        Color bg = rows++ % 2 == 1 ? STRIPE : null;
        for (int i = 0; i < columns.size(); i++) {
            ReportColumn c = columns.get(i);
            PdfPCell cell = new PdfPCell(body.phrase(safe(ReportWriter.text(values.get(i), c.type())), fonts));
            cell.setPadding(2.5f);
            if (bg != null) cell.setBackgroundColor(bg);
            boolean number = c.type() != ReportColumn.Type.TEXT && c.type() != ReportColumn.Type.DATE && c.type() != ReportColumn.Type.DATETIME;
            if (number) cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
            table.addCell(cell);
        }
        if (++pending >= CHUNK) flushTable();
    }

    private void flushTable() throws IOException {
        try {
            doc.add(table);
            pending = 0;
        } catch (DocumentException e) {
            throw new IOException("Could not write the PDF", e);
        }
    }

    @Override
    public void finish() throws IOException {
        try {
            table.setComplete(true);
            doc.add(table);
            if (rows == 0) doc.add(new Paragraph(PdfFonts.phrase("No rows match these filters.", 9, false, INK)));
            doc.close();
            out.flush();
        } catch (DocumentException e) {
            throw new IOException("Could not finish the PDF", e);
        }
    }

    private static String safe(String s) {
        String t = PdfFonts.clean(s);
        return t.length() > MAX_TEXT ? t.substring(0, MAX_TEXT - 1) + "..." : t;
    }

    /** "Page n" at the bottom right of every page. */
    private static final class PageNumbers extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            Rectangle page = document.getPageSize();
            ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT, SMALL.phrase("Page " + writer.getPageNumber()), page.getRight(28), page.getBottom(18), 0);
        }
    }
}
