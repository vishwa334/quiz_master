package com.project.quizmasterbackend.reports;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.GoneException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.reports.ReportDef.Built;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.services.PublicRateLimiter;
import com.project.quizmasterbackend.storage.StorageService;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Report exports (CSV, Excel, PDF). State machine of an export job: QUEUED, then RUNNING (the job runner took it), then DONE (file ready for 7
 * days) or FAILED; DONE becomes EXPIRED when the file is removed. Moved by the system only; the person who asked is the only one who can see
 * or download it. A report of up to 5,000 rows is written and returned at once; a bigger one becomes a job and the person is emailed when the
 * file is ready. The scope of the caller is stored with the job, so the job reads exactly what the caller could read when they asked.
 */
@Service
public class ExportService {

    static final int MAX_ACTIVE_JOBS = 3;
    static final int REQUESTS_PER_HOUR = 30;

    /** What an export request gives back: the file itself (small reports) or the queued job (large ones). */
    public record Outcome(byte[] bytes, String fileName, ReportFormat format, ExportView job) {
    }

    public record ExportView(long id, String reportKey, String reportTitle, String format, String status, Long rowCount, Long sizeBytes, Instant createdAt,
                             Instant finishedAt, Instant expiresAt, String error, String downloadUrl) {
    }

    public record Download(Resource resource, String fileName, ReportFormat format, long sizeBytes) {
    }

    private final JdbcTemplate jdbc;
    private final ReportCatalog catalog;
    private final ReportScopes scopes;
    private final ReportService reports;
    private final StorageService storage;
    private final PublicRateLimiter limiter;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final ObjectMapper json;
    // not final: tests lower them to try the background path with a few rows
    private volatile long directMaxRows;
    private volatile long maxRows;
    private volatile long pdfMaxRows;

    public ExportService(JdbcTemplate jdbc, ReportCatalog catalog, ReportScopes scopes, ReportService reports, StorageService storage,
                         PublicRateLimiter limiter, AuditService audit, TenantLookup lookup, ObjectMapper json,
                         @Value("${app.exports.direct-max-rows:5000}") long directMaxRows, @Value("${app.exports.max-rows:250000}") long maxRows, @Value("${app.exports.pdf-max-rows:20000}") long pdfMaxRows) {
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.scopes = scopes;
        this.reports = reports;
        this.storage = storage;
        this.limiter = limiter;
        this.audit = audit;
        this.lookup = lookup;
        this.json = json;
        this.directMaxRows = directMaxRows;
        this.maxRows = maxRows;
        this.pdfMaxRows = pdfMaxRows;
    }

    /** Exports the report for the caller. 400 EXPORT_TOO_LARGE above the limits; 429 when too many exports are waiting or were asked for. */
    @Transactional
    public Outcome export(String key, ReportFilters filters, ReportFormat format) {
        ReportScope scope = scopes.current();
        ReportDef def = catalog.require(key, scope);
        catalog.checkFilters(def, scope, filters);
        limiter.check("export:user:" + scope.userId(), REQUESTS_PER_HOUR, Duration.ofHours(1));
        Built built = def.builder().build(scope, filters);
        long limit = format == ReportFormat.PDF ? pdfMaxRows : maxRows;
        long rows = reports.countUpTo(built, limit + 1);
        if (rows > limit) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EXPORT_TOO_LARGE", "This report has more than " + String.format("%,d", limit)
                    + " rows" + (format == ReportFormat.PDF ? " for a PDF (use Excel or CSV for a large report)" : "") + ". Narrow it with the filters.");
        }
        if (rows <= directMaxRows) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try {
                ReportWriter w = format.open(out);
                w.begin(def.title(), filters.describe(), def.columns());
                reports.stream(def, built, w);
                w.finish();
            } catch (IOException e) {
                throw new IllegalStateException("Could not write the report", e);
            }
            return new Outcome(out.toByteArray(), fileName(def.key(), Instant.now(), format), format, null);
        }
        Integer active = jdbc.queryForObject("select count(*) from export_job where user_id = ? and status in ('QUEUED', 'RUNNING')", Integer.class, scope.userId());
        if (active != null && active >= MAX_ACTIVE_JOBS) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_EXPORTS", "You already have " + MAX_ACTIVE_JOBS
                    + " exports being prepared. Wait for one to finish.");
        }
        Long id = jdbc.queryForObject("insert into export_job (user_id, report_key, filters, scope, format) values (?, ?, ?::jsonb, ?::jsonb, ?) returning id", Long.class,
                scope.userId(), def.key(), toJson(filters), toJson(scope), format.name());
        audit.record(scope.userId(), scope.organisationId(), AuditAction.EXPORT_REQUESTED, "EXPORT", id, def.key() + " " + format.name() + ", about " + rows + " rows");
        return new Outcome(null, null, format, view(id));
    }

    @Transactional(readOnly = true)
    public CursorPage<ExportView> list(Long cursor, int limit) {
        long me = lookup.context().userId();
        StringBuilder sql = new StringBuilder(SELECT + " where user_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(me);
        if (cursor != null) {
            sql.append(" and id < ?");
            args.add(cursor);
        }
        sql.append(" order by id desc limit ?");
        args.add(limit + 1);
        List<ExportView> rows = jdbc.query(sql.toString(), (rs, i) -> mapView(rs), args.toArray());
        boolean more = rows.size() > limit;
        List<ExportView> page = more ? rows.subList(0, limit) : rows;
        return new CursorPage<>(List.copyOf(page), more ? page.get(page.size() - 1).id() : null);
    }

    /** One of the caller's own exports; another person's is a 404. */
    @Transactional(readOnly = true)
    public ExportView get(long id) {
        return view(id);
    }

    /**
     * The file of a finished export. 404 for anyone but the owner, 409 EXPORT_NOT_READY while it is being prepared (or EXPORT_FAILED),
     * 410 EXPORT_EXPIRED after the 7 days.
     */
    @Transactional(readOnly = true)
    public Download download(long id) {
        long me = lookup.context().userId();
        List<Object[]> rows = jdbc.query("select status, storage_key, expires_at, format, report_key, created_at, size_bytes from export_job where id = ? and user_id = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getString(2), rs.getTimestamp(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6), rs.getLong(7)}, id, me);
        if (rows.isEmpty()) throw new NotFoundException("Export", id);
        Object[] r = rows.get(0);
        String status = (String) r[0];
        Timestamp expires = (Timestamp) r[2];
        if ("QUEUED".equals(status) || "RUNNING".equals(status)) throw new ApiException(HttpStatus.CONFLICT, "EXPORT_NOT_READY", "This export is still being prepared.");
        if ("FAILED".equals(status)) throw new ApiException(HttpStatus.CONFLICT, "EXPORT_FAILED", "This export could not be prepared. Ask for it again.");
        if ("EXPIRED".equals(status) || expires == null || expires.toInstant().isBefore(Instant.now()) || r[1] == null) {
            throw new GoneException("EXPORT_EXPIRED", "This export is no longer available. Ask for it again.");
        }
        Resource res = storage.load((String) r[1]).orElseThrow(() -> new GoneException("EXPORT_EXPIRED", "This export is no longer available. Ask for it again."));
        ReportFormat format = ReportFormat.valueOf((String) r[3]);
        return new Download(res, fileName((String) r[4], ((Timestamp) r[5]).toInstant(), format), format, (Long) r[6]);
    }

    // ---------------------------------------------------------------- views

    private static final String SELECT = "select id, report_key, format, status, row_count, size_bytes, created_at, finished_at, expires_at, error from export_job";

    private ExportView view(long id) {
        long me = lookup.context().userId();
        List<ExportView> rows = jdbc.query(SELECT + " where id = ? and user_id = ?", (rs, i) -> mapView(rs), id, me);
        if (rows.isEmpty()) throw new NotFoundException("Export", id);
        return rows.get(0);
    }

    private ExportView mapView(java.sql.ResultSet rs) throws java.sql.SQLException {
        String status = rs.getString("status");
        Timestamp expires = rs.getTimestamp("expires_at");
        // a finished file past its date is expired even before the hourly clean-up has removed it
        if ("DONE".equals(status) && expires != null && expires.toInstant().isBefore(Instant.now())) status = "EXPIRED";
        long rowCount = rs.getLong("row_count");
        boolean hasRows = !rs.wasNull();
        long size = rs.getLong("size_bytes");
        boolean hasSize = !rs.wasNull();
        Timestamp finished = rs.getTimestamp("finished_at");
        String key = rs.getString("report_key");
        long id = rs.getLong("id");
        return new ExportView(id, key, titleOf(key), rs.getString("format"), status, hasRows ? rowCount : null, hasSize ? size : null,
                rs.getTimestamp("created_at").toInstant(), finished == null ? null : finished.toInstant(), expires == null ? null : expires.toInstant(),
                rs.getString("error"), "DONE".equals(status) ? "/api/exports/" + id + "/download" : null);
    }

    private String titleOf(String key) {
        return catalog.all().stream().filter(d -> d.key().equals(key)).map(ReportDef::title).findFirst().orElse(key);
    }

    static String fileName(String reportKey, Instant at, ReportFormat format) {
        return reportKey + "-" + LocalDate.ofInstant(at, ReportFilters.IST) + "." + format.extension();
    }

    private String toJson(Object o) {
        try {
            return json.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the export request", e);
        }
    }
}
