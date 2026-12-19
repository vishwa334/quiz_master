package com.project.quizmasterbackend.reports;

import com.project.quizmasterbackend.reports.ReportDef.Built;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs reports. A page is one query of at most {@code limit + 1} rows below the cursor (no offsets, no counting); an export reads the same query
 * in chunks of 1,000 by key, so a report of any size is written with a constant amount of memory.
 */
@Service
public class ReportService {

    public static final int CHUNK = 1000;

    /** What GET /api/reports lists for the caller. */
    public record CatalogEntry(String key, String title, String description, List<String> filters, List<String> statuses, List<ReportColumn> columns) {
    }

    /** One page of a report: rows are arrays in the order of {@code columns}; nextCursor null means no more. */
    public record Page(String key, String title, List<ReportColumn> columns, List<List<Object>> rows, Long nextCursor, String filters) {
    }

    private record Row(long key, List<Object> values) {
    }

    private final JdbcTemplate jdbc;
    private final ReportCatalog catalog;
    private final ReportScopes scopes;

    public ReportService(JdbcTemplate jdbc, ReportCatalog catalog, ReportScopes scopes) {
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.scopes = scopes;
    }

    @Transactional(readOnly = true)
    public List<CatalogEntry> catalog() {
        ReportScope scope = scopes.current();
        return catalog.availableTo(scope).stream().map(d -> new CatalogEntry(d.key(), d.title(), d.description(),
                d.filters().stream().sorted().toList(), d.statuses().stream().sorted().toList(), d.columns())).toList();
    }

    @Transactional(readOnly = true)
    public Page page(String key, ReportFilters filters, Long cursor, int limit) {
        ReportScope scope = scopes.current();
        ReportDef def = catalog.require(key, scope);
        catalog.checkFilters(def, scope, filters);
        Built b = def.builder().build(scope, filters);
        List<Row> rows = fetch(def, b, cursor, limit + 1);
        boolean more = rows.size() > limit;
        List<Row> pageRows = more ? rows.subList(0, limit) : rows;
        List<List<Object>> out = new ArrayList<>(pageRows.size());
        for (Row r : pageRows) out.add(display(r.values()));
        return new Page(def.key(), def.title(), def.columns(), out, more ? pageRows.get(pageRows.size() - 1).key() : null, filters.describe());
    }

    /** How many rows the query has, counting at most {@code cap} of them. */
    public long countUpTo(Built b, long cap) {
        List<Object> args = new ArrayList<>(b.args());
        args.add(cap);
        Long n = jdbc.queryForObject(b.countSql(), Long.class, args.toArray());
        return n == null ? 0 : n;
    }

    /** Writes every row of the query to the writer, 1,000 at a time. @return how many rows were written */
    public long stream(ReportDef def, Built b, ReportWriter writer) throws java.io.IOException {
        long total = 0;
        Long cursor = null;
        while (true) {
            List<Row> rows = fetch(def, b, cursor, CHUNK);
            for (Row r : rows) writer.row(r.values());
            total += rows.size();
            if (rows.size() < CHUNK) return total;
            cursor = rows.get(rows.size() - 1).key();
        }
    }

    private List<Row> fetch(ReportDef def, Built b, Long cursor, int limit) {
        List<Object> args = new ArrayList<>(b.args());
        if (cursor != null) args.add(cursor);
        args.add(limit);
        List<ReportColumn> cols = def.columns();
        return jdbc.query(b.pageSql(cursor != null), (rs, i) -> mapRow(rs, cols), args.toArray());
    }

    private static Row mapRow(ResultSet rs, List<ReportColumn> cols) throws SQLException {
        List<Object> values = new ArrayList<>(cols.size());
        for (int i = 0; i < cols.size(); i++) {
            int idx = i + 2;
            values.add(switch (cols.get(i).type()) {
                case TEXT -> rs.getString(idx);
                case INT -> {
                    long v = rs.getLong(idx);
                    yield rs.wasNull() ? null : (Object) v;
                }
                case DECIMAL, PERCENT -> {
                    BigDecimal v = rs.getBigDecimal(idx);
                    yield v == null ? null : v.setScale(2, java.math.RoundingMode.HALF_UP);
                }
                case MONEY -> {
                    long v = rs.getLong(idx);
                    yield rs.wasNull() ? null : BigDecimal.valueOf(v, 2);
                }
                case DATE -> rs.getObject(idx, LocalDate.class);
                case DATETIME -> rs.getObject(idx, LocalDateTime.class);
            });
        }
        return new Row(rs.getLong(1), values);
    }

    /** The JSON form of a row: dates as text (YYYY-MM-DD, or YYYY-MM-DD HH:mm), numbers as numbers. */
    private static List<Object> display(List<Object> values) {
        List<Object> out = new ArrayList<>(values.size());
        for (Object v : values) {
            if (v instanceof LocalDateTime t) out.add(ReportWriter.DATE_TIME.format(t));
            else if (v instanceof LocalDate d) out.add(ReportWriter.DATE.format(d));
            else out.add(v);
        }
        return out;
    }
}
