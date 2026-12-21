package com.project.quizmasterbackend.imports;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads a CSV (the member file by default, or another column set through a Spec): UTF-8 (a BOM is allowed), comma separated, quoted cells (with commas, quotes and line breaks),
 * header row with case-insensitive names and aliases in any order. At most 1,000 data rows and 1 MB. Blank lines and
 * lines with only empty cells are skipped. Every problem with the file as a whole is a 400 on the field "file".
 */
public final class CsvImportParser {

    public static final int MAX_ROWS = 1000;
    public static final int MAX_BYTES = 1024 * 1024;

    /**
     * One data row.
     *
     * @param rowNo      the row number in the spreadsheet (the header is row 1, the first data row is 2)
     * @param cells      canonical column name to trimmed text (every known column present; empty when the cell is empty)
     * @param extraCells true when the row has non-empty cells beyond the header
     */
    public record RawRow(int rowNo, Map<String, String> cells, boolean extraCells) {
        public String get(String column) {
            return cells.getOrDefault(column, "");
        }
    }

    /**
     * The columns of one kind of file: canonical names in output order, the ones that must be in the header, and the
     * header normaliser (null for an unknown column). The member CSV is MEMBERS; the question CSV has its own.
     */
    public record Spec(List<String> all, List<String> required, java.util.function.Function<String, String> canonical) {
    }

    public static final Spec MEMBERS = new Spec(ImportColumns.ALL, ImportColumns.REQUIRED, ImportColumns::canonical);

    private CsvImportParser() {
    }

    public static List<RawRow> parse(byte[] bytes) {
        return parse(bytes, MEMBERS);
    }

    public static List<RawRow> parse(byte[] bytes, Spec spec) {
        if (bytes == null || bytes.length == 0) throw fail("The file is empty");
        if (bytes.length > MAX_BYTES) throw fail("The file must be 1 MB or smaller");
        String text = decode(bytes);
        if (text.startsWith("\uFEFF")) text = text.substring(1);

        List<RawRow> rows = new ArrayList<>();
        try (CSVParser parser = CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(true).build().parse(new StringReader(text))) {
            Map<Integer, String> columnAt = null;
            int headerSize = 0;
            for (CSVRecord rec : parser) {
                if (columnAt == null) {
                    columnAt = readHeader(rec, spec);
                    headerSize = rec.size();
                    continue;
                }
                RawRow row = toRow(rec, columnAt, headerSize, spec);
                if (row == null) continue;
                if (rows.size() >= MAX_ROWS) throw fail("The file has more than " + MAX_ROWS + " data rows; split it into smaller files");
                rows.add(row);
            }
            if (columnAt == null) throw fail("The file has no header row");
        } catch (IOException | UncheckedIOException | IllegalStateException e) {
            throw fail("The file is not a valid CSV (check the quotes around cells)");
        }
        if (rows.isEmpty()) throw fail("The file has no data rows");
        return rows;
    }

    private static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw fail("The file must be UTF-8 text (in Excel: Save as \"CSV UTF-8\")");
        }
    }

    private static Map<Integer, String> readHeader(CSVRecord header, Spec spec) {
        Map<Integer, String> columnAt = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < header.size(); i++) {
            String name = spec.canonical().apply(header.get(i));
            if (name == null) continue; // unknown columns (for example "errors" from errors.csv) are ignored
            if (!seen.add(name)) throw fail("Column \"" + name + "\" appears more than once in the header");
            columnAt.put(i, name);
        }
        List<String> missing = spec.required().stream().filter(c -> !seen.contains(c)).toList();
        if (!missing.isEmpty()) throw fail("Missing required column(s): " + String.join(", ", missing));
        return columnAt;
    }

    private static RawRow toRow(CSVRecord rec, Map<Integer, String> columnAt, int headerSize, Spec spec) {
        Map<String, String> cells = new LinkedHashMap<>();
        for (String c : spec.all()) cells.put(c, "");
        boolean any = false;
        boolean extra = false;
        for (int i = 0; i < rec.size(); i++) {
            String value = rec.get(i).trim();
            if (value.isEmpty()) continue;
            any = true;
            String column = columnAt.get(i);
            if (column != null) cells.put(column, value);
            else if (i >= headerSize) extra = true;
        }
        if (!any) return null; // a line such as ",,,,,"
        return new RawRow((int) rec.getRecordNumber(), cells, extra);
    }

    private static FieldValidationException fail(String message) {
        return new FieldValidationException("file", message);
    }
}
