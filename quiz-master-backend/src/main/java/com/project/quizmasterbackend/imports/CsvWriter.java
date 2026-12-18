package com.project.quizmasterbackend.imports;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Writes CSV files we export. Every cell that starts with = + - @ tab or CR is prefixed with a single quote so a
 * spreadsheet never runs it as a formula (CSV injection); cells with commas, quotes or line breaks are quoted.
 */
public final class CsvWriter {

    private final StringBuilder out = new StringBuilder();

    public CsvWriter row(List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) out.append(',');
            out.append(cell(cells.get(i)));
        }
        out.append("\r\n");
        return this;
    }

    public CsvWriter row(String... cells) {
        return row(List.of(cells));
    }

    public byte[] bytes() {
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** UTF-8 with a byte order mark, so Excel opens non-ASCII names correctly. */
    public byte[] bytesWithBom() {
        byte[] body = bytes();
        byte[] all = new byte[body.length + 3];
        all[0] = (byte) 0xEF;
        all[1] = (byte) 0xBB;
        all[2] = (byte) 0xBF;
        System.arraycopy(body, 0, all, 3, body.length);
        return all;
    }

    /** One escaped cell (see the class comment). Null is an empty cell. */
    public static String cell(String value) {
        if (value == null || value.isEmpty()) return "";
        String v = value;
        char first = v.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            v = "'" + v;
        }
        boolean quote = v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0;
        return quote ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }
}
