package com.project.quizmasterbackend.reports;

import com.project.quizmasterbackend.imports.CsvWriter;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** CSV: UTF-8 with a byte order mark (Excel reads names right) and the formula guard of {@link CsvWriter} on every cell. Streams row by row. */
final class CsvReportWriter implements ReportWriter {

    private final OutputStream out;
    private Writer w;
    private List<ReportColumn> columns;

    CsvReportWriter(OutputStream out) {
        this.out = out;
    }

    @Override
    public void begin(String title, String filtersLine, List<ReportColumn> columns) throws IOException {
        this.columns = columns;
        out.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
        w = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) b.append(',');
            b.append(CsvWriter.cell(columns.get(i).label()));
        }
        w.write(b.append("\r\n").toString());
    }

    @Override
    public void row(List<Object> values) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) b.append(',');
            b.append(CsvWriter.cell(ReportWriter.text(values.get(i), columns.get(i).type())));
        }
        w.write(b.append("\r\n").toString());
    }

    @Override
    public void finish() throws IOException {
        w.flush();
    }
}
