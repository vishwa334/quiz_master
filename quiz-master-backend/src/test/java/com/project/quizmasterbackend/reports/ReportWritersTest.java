package com.project.quizmasterbackend.reports;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The three file writers on their own (no database): content, formatting and the guards. */
class ReportWritersTest {

    static final List<ReportColumn> COLUMNS = List.of(ReportColumn.of("date", "Date", ReportColumn.Type.DATETIME), ReportColumn.text("name", "Name"),
            ReportColumn.of("day", "Day", ReportColumn.Type.DATE), ReportColumn.of("n", "Count", ReportColumn.Type.INT), ReportColumn.of("pct", "Percentage", ReportColumn.Type.PERCENT));

    static List<Object> row(String name, int n) {
        return Arrays.asList(LocalDateTime.of(2026, 12, 19, 14, 5), name, LocalDate.of(2026, 12, 19), (long) n, new BigDecimal("66.67"));
    }

    byte[] write(ReportFormat format, int rows, String nameOf) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ReportWriter w = format.open(out);
        w.begin("Results", "From 2026-12-01 to 2026-12-19", COLUMNS);
        for (int i = 0; i < rows; i++) w.row(row(nameOf + i, i));
        w.finish();
        return out.toByteArray();
    }

    @Test
    void csvHasBomHeaderDatesAsText() throws Exception {
        byte[] csv = write(ReportFormat.CSV, 2, "Asha ");
        assertThat(csv[0] & 0xFF).isEqualTo(0xEF);
        assertThat(csv[1] & 0xFF).isEqualTo(0xBB);
        assertThat(csv[2] & 0xFF).isEqualTo(0xBF);
        String text = new String(csv, 3, csv.length - 3, StandardCharsets.UTF_8);
        String[] lines = text.split("\r\n");
        assertThat(lines[0]).isEqualTo("Date,Name,Day,Count,Percentage");
        assertThat(lines[1]).isEqualTo("2026-12-19 14:05,Asha 0,2026-12-19,0,66.67");
        assertThat(lines).hasSize(3);
    }

    @Test
    void csvNeverLetsASpreadsheetRunAFormulaAndQuotesCommas() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ReportWriter w = ReportFormat.CSV.open(out);
        w.begin("x", "", COLUMNS);
        w.row(Arrays.asList(null, "=HYPERLINK(\"http://evil\")", null, null, null));
        w.row(Arrays.asList(null, "+1,2", null, null, null));
        w.row(Arrays.asList(null, "@cmd", null, null, null));
        w.finish();
        String text = out.toString(StandardCharsets.UTF_8);
        assertThat(text).doesNotContain(",=HYPERLINK").doesNotContain(",\"=HYPERLINK").doesNotContain(",@cmd");
        assertThat(text).contains("'=HYPERLINK").contains("'@cmd").contains("\"'+1,2\"");
    }

    @Test
    void excelHasStyledHeaderFrozenPaneRealDatesAndNumbers() throws Exception {
        byte[] xlsx = write(ReportFormat.XLSX, 1500, "Name ");
        assertThat(new String(xlsx, 0, 2, StandardCharsets.ISO_8859_1)).isEqualTo("PK");
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet sheet = book.getSheet("Results");
            assertThat(sheet).isNotNull();
            assertThat(sheet.getLastRowNum()).isEqualTo(1500);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Date");
            assertThat(book.getFontAt(sheet.getRow(0).getCell(0).getCellStyle().getFontIndex()).getBold()).isTrue();
            assertThat(sheet.getPaneInformation()).as("frozen header").isNotNull();
            assertThat(sheet.getPaneInformation().getHorizontalSplitPosition()).isEqualTo((short) 1);
            Cell date = sheet.getRow(2).getCell(0);
            assertThat(DateUtil.isCellDateFormatted(date)).isTrue();
            assertThat(date.getLocalDateTimeCellValue()).isEqualTo(LocalDateTime.of(2026, 12, 19, 14, 5));
            assertThat(date.getCellStyle().getDataFormatString()).isEqualTo("yyyy-mm-dd hh:mm");
            assertThat(DateUtil.isCellDateFormatted(sheet.getRow(2).getCell(2))).isTrue();
            assertThat(sheet.getRow(2).getCell(2).getCellStyle().getDataFormatString()).isEqualTo("yyyy-mm-dd");
            assertThat(sheet.getRow(2).getCell(3).getNumericCellValue()).isEqualTo(1.0);
            assertThat(sheet.getRow(2).getCell(4).getNumericCellValue()).isEqualTo(66.67);
            assertThat(sheet.getRow(1500).getCell(1).getStringCellValue()).isEqualTo("Name 1499");
            assertThat(sheet.getColumnWidth(1)).isGreaterThan(sheet.getColumnWidth(3));
        }
    }

    @Test
    void excelKeepsAFormulaLookingTextAsText() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ReportWriter w = ReportFormat.XLSX.open(out);
        w.begin("A/B: report?", "", COLUMNS);
        w.row(Arrays.asList(null, "=1+1", null, null, null));
        w.finish();
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            Cell c = book.getSheetAt(0).getRow(1).getCell(1);
            assertThat(c.getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
            assertThat(c.getStringCellValue()).isEqualTo("=1+1");
        }
    }

    @Test
    void pdfIsLandscapeWithTitleFiltersAndPageNumbersOnEveryPage() throws Exception {
        byte[] pdf = write(ReportFormat.PDF, 1000, "Person ");
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        PdfReader reader = new PdfReader(pdf);
        try {
            assertThat(reader.getNumberOfPages()).isGreaterThan(3);
            assertThat(reader.getPageSizeWithRotation(1).getWidth()).isGreaterThan(reader.getPageSizeWithRotation(1).getHeight());
            PdfTextExtractor x = new PdfTextExtractor(reader);
            String first = x.getTextFromPage(1);
            assertThat(first).contains("Results").contains("From 2026-12-01 to 2026-12-19").contains("Generated").contains("Page 1").contains("Person 0");
            String second = x.getTextFromPage(2);
            assertThat(second).contains("Page 2").as("the table header repeats").contains("Percentage");
            String last = x.getTextFromPage(reader.getNumberOfPages());
            assertThat(last).contains("Person 999");
        } finally {
            reader.close();
        }
    }

    @Test
    void pdfWithNoRowsSaysSoAndOddCharactersDoNotBreakIt() throws Exception {
        byte[] none = write(ReportFormat.PDF, 0, "x");
        PdfReader r = new PdfReader(none);
        assertThat(new PdfTextExtractor(r).getTextFromPage(1)).contains("No rows match");
        r.close();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ReportWriter w = ReportFormat.PDF.open(out);
        w.begin("Title", "", COLUMNS);
        w.row(Arrays.asList(null, "Zo\u00eb \u4e2d\u6587 \ud83d\ude00 tab\tnew\nline", null, null, null));
        w.finish();
        r = new PdfReader(out.toByteArray());
        assertThat(new PdfTextExtractor(r).getTextFromPage(1)).contains("Zo\u00eb");
        r.close();
    }

    @Test
    void pdfPrintsHindiAndLatinNamesAndTitlesAndReadsBackWithPdfbox() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ReportWriter w = ReportFormat.PDF.open(out);
        w.begin("परिणाम Results", "College: सनराइज कॉलेज", COLUMNS);
        w.row(row("प्रिया शर्मा", 1));
        w.row(row("Priya Sharma", 2));
        w.row(row("Priya प्रिया Sharma", 3));
        w.row(Arrays.asList(null, "李 Lee", null, null, null));
        w.finish();
        try (org.apache.pdfbox.pdmodel.PDDocument doc = org.apache.pdfbox.Loader.loadPDF(out.toByteArray())) {
            String text = java.text.Normalizer.normalize(new org.apache.pdfbox.text.PDFTextStripper().getText(doc), java.text.Normalizer.Form.NFC).replaceAll("\\s+", " ");
            assertThat(text).contains("परिणाम Results", "सनराइज कॉलेज", "प्रिया शर्मा", "Priya Sharma", "Priya प्रिया Sharma", "? Lee");
            assertThat(text).doesNotContain("???");
        }
    }

    @Test
    void formatNamesParseAndAnythingElseIsRefused() {
        assertThat(ReportFormat.parse("CSV")).isEqualTo(ReportFormat.CSV);
        assertThat(ReportFormat.parse("xlsx")).isEqualTo(ReportFormat.XLSX);
        assertThat(ReportFormat.parse("Excel")).isEqualTo(ReportFormat.XLSX);
        assertThat(ReportFormat.parse(" pdf ")).isEqualTo(ReportFormat.PDF);
        assertThatThrownBy(() -> ReportFormat.parse("doc")).isInstanceOf(com.project.quizmasterbackend.exceptions.FieldValidationException.class);
        assertThatThrownBy(() -> ReportFormat.parse(null)).isInstanceOf(com.project.quizmasterbackend.exceptions.FieldValidationException.class);
    }

    @Test
    void filtersDescribeThemselvesAndRefuseAnEndBeforeTheStart() {
        assertThat(ReportFilters.NONE.describe()).isEqualTo("No filters");
        ReportFilters f = new ReportFilters(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 19), null, 4L, null, null, null, " passed ", null, "stripe");
        assertThat(f.status()).isEqualTo("PASSED");
        assertThat(f.gateway()).isEqualTo("STRIPE");
        assertThat(f.describe()).isEqualTo("From 2026-12-01 to 2026-12-19, department 4, status PASSED, gateway STRIPE");
        // India time: the day starts at 18:30 UTC of the day before, and "to" includes its whole day
        assertThat(f.fromInstant().toString()).isEqualTo("2026-11-30T18:30:00Z");
        assertThat(f.toExclusive().toString()).isEqualTo("2026-12-19T18:30:00Z");
        assertThatThrownBy(() -> new ReportFilters(LocalDate.of(2026, 12, 19), LocalDate.of(2026, 12, 1), null, null, null, null, null, null, null, null))
                .isInstanceOf(com.project.quizmasterbackend.exceptions.FieldValidationException.class);
    }

    @Test
    void sqlBuilderKeepsValuesOutOfTheTextAndEmptyListsMatchNothing() {
        Sql s = new Sql().and("a = ?", 1).and("b = ? and c = ?", 2, 3).in("d", List.of(7L, 8L));
        assertThat(s.where()).isEqualTo("a = ? and b = ? and c = ? and d in (?, ?)");
        assertThat(s.args()).containsExactly(1, 2, 3, 7L, 8L);
        assertThat(new Sql().in("d", List.of()).where()).isEqualTo("false");
        assertThat(new Sql().where()).isEqualTo("true");
    }
}
