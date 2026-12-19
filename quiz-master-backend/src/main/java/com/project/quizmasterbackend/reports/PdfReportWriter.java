package com.project.quizmasterbackend.reports;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.time.LocalDateTime;
import java.util.List;

/**
 * PDF: landscape A4, the title, the filters used, the time it was made (India time) and "Page n" on every page; the table repeats its header
 * on each page and is handed to the document in chunks, so a long report is never built whole in memory. Text is drawn with the standard
 * font, so characters outside Western European text print as "?".
 */
final class PdfReportWriter implements ReportWriter {

    private static final int CHUNK = 200;
    private static final int MAX_TEXT = 90;
    private static final Color INDIGO = new Color(0x43, 0x38, 0xCA);
    private static final Color STRIPE = new Color(0xF3, 0xF4, 0xF6);
    private static final Charset WIN_ANSI = Charset.forName("windows-1252");

    private final OutputStream out;
    private Document doc;
    private PdfWriter writer;
    private PdfPTable table;
    private List<ReportColumn> columns;
    private Font body;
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
            writer.setPageEvent(new PageNumbers());
            doc.open();
            Font h1 = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, INDIGO);
            Font small = FontFactory.getFont(FontFactory.HELVETICA, 8, new Color(0x6B, 0x72, 0x80));
            doc.add(new Paragraph(safe(title), h1));
            doc.add(new Paragraph(safe(filtersLine), small));
            doc.add(new Paragraph("Generated " + ReportWriter.DATE_TIME.format(LocalDateTime.now(ReportFilters.IST)) + " IST", small));
            doc.add(new Paragraph(" ", small));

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
            Font headFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7, Color.WHITE);
            for (ReportColumn c : columns) {
                PdfPCell cell = new PdfPCell(new Phrase(safe(c.label()), headFont));
                cell.setBackgroundColor(INDIGO);
                cell.setPadding(3);
                table.addCell(cell);
            }
            body = FontFactory.getFont(FontFactory.HELVETICA, 7, new Color(0x1F, 0x29, 0x37));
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
            PdfPCell cell = new PdfPCell(new Phrase(safe(ReportWriter.text(values.get(i), c.type())), body));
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
            if (rows == 0) doc.add(new Paragraph("No rows match these filters.", FontFactory.getFont(FontFactory.HELVETICA, 9)));
            doc.close();
            out.flush();
        } catch (DocumentException e) {
            throw new IOException("Could not finish the PDF", e);
        }
    }

    private static String safe(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        var encoder = WIN_ANSI.newEncoder();
        s.codePoints().forEach(cp -> {
            if (cp < 32 || cp == 127) b.append(' ');
            else if (cp <= 0xFFFF && encoder.canEncode((char) cp)) b.append((char) cp);
            else b.append('?');
        });
        String t = b.toString().replaceAll("\\s+", " ").trim();
        return t.length() > MAX_TEXT ? t.substring(0, MAX_TEXT - 1) + "..." : t;
    }

    /** "Page n" at the bottom right of every page. */
    private static final class PageNumbers extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            Rectangle page = document.getPageSize();
            ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT, new Phrase("Page " + writer.getPageNumber(),
                    FontFactory.getFont(FontFactory.HELVETICA, 8, new Color(0x6B, 0x72, 0x80))), page.getRight(28), page.getBottom(18), 0);
        }
    }
}
