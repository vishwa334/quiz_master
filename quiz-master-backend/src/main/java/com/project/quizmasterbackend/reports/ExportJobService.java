package com.project.quizmasterbackend.reports;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.email.HourlyTask;
import com.project.quizmasterbackend.reports.ReportDef.Built;
import com.project.quizmasterbackend.services.AccountEmails;
import com.project.quizmasterbackend.storage.StorageService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.BufferedOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Prepares queued exports. One run takes up to {@code app.exports.concurrency} (default 2) jobs, each claimed with
 * FOR UPDATE SKIP LOCKED so two servers never take the same job, writes each report to a temporary file (a constant amount of memory),
 * stores the file, marks the job DONE for 7 days and queues the "export ready" email. A job that fails is FAILED with a short reason, never
 * retried by itself. RUNNING jobs left behind by a crash go back to QUEUED. Also the hourly clean-up of expired files.
 */
@Service
public class ExportJobService implements HourlyTask {

    private static final Logger log = LoggerFactory.getLogger(ExportJobService.class);
    static final Duration STUCK_AFTER = Duration.ofMinutes(30);

    private record Claimed(long id, long userId, String reportKey, String filters, String scope, ReportFormat format) {
    }

    private final JdbcTemplate jdbc;
    private final ReportCatalog catalog;
    private final ReportService reports;
    private final StorageService storage;
    private final EmailService emails;
    private final MailAfterCommit mail;
    private final ObjectMapper json;
    private final int concurrency;
    private final long retentionDays;
    private final String publicBaseUrl;
    private ExecutorService pool;

    public ExportJobService(JdbcTemplate jdbc, ReportCatalog catalog, ReportService reports, StorageService storage, EmailService emails, MailAfterCommit mail, ObjectMapper json,
                            @Value("${app.exports.concurrency:2}") int concurrency, @Value("${app.exports.retention-days:7}") long retentionDays,
                            @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.reports = reports;
        this.storage = storage;
        this.emails = emails;
        this.mail = mail;
        this.json = json;
        this.concurrency = Math.max(1, Math.min(4, concurrency));
        this.retentionDays = retentionDays;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    @PreDestroy
    void stop() {
        if (pool != null) pool.shutdownNow();
    }

    /** One run of the job runner. @return how many jobs were taken (finished or failed) */
    public int runOnce() {
        recoverStuck();
        List<Claimed> claimed = new ArrayList<>();
        for (int i = 0; i < concurrency; i++) {
            Claimed c = claim();
            if (c == null) break;
            claimed.add(c);
        }
        if (claimed.size() == 1) {
            execute(claimed.get(0));
        } else if (claimed.size() > 1) {
            if (pool == null) pool = Executors.newFixedThreadPool(concurrency, r -> {
                Thread t = new Thread(r, "export-job");
                t.setDaemon(true);
                return t;
            });
            List<Future<?>> running = new ArrayList<>();
            for (Claimed c : claimed) running.add(pool.submit(() -> execute(c)));
            for (Future<?> f : running) {
                try {
                    f.get();
                } catch (Exception e) {
                    log.error("An export job thread failed: {}", e.getClass().getSimpleName());
                }
            }
        }
        return claimed.size();
    }

    private Claimed claim() {
        List<Claimed> rows = jdbc.query("update export_job set status = 'RUNNING', started_at = now() where id = ("
                + "select id from export_job where status = 'QUEUED' order by id limit 1 for update skip locked) "
                + "returning id, user_id, report_key, filters::text, scope::text, format",
                (rs, i) -> new Claimed(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), ReportFormat.valueOf(rs.getString(6))));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void recoverStuck() {
        int n = jdbc.update("update export_job set status = 'QUEUED', started_at = null where status = 'RUNNING' and started_at < ?",
                java.sql.Timestamp.from(Instant.now().minus(STUCK_AFTER)));
        if (n > 0) log.warn("{} export job(s) were left running and are queued again", n);
    }

    private void execute(Claimed job) {
        Path tmp = null;
        String storedKey = null;
        try {
            ReportScope scope = json.readValue(job.scope(), ReportScope.class);
            ReportFilters filters = json.readValue(job.filters(), ReportFilters.class);
            ReportDef def = catalog.require(job.reportKey(), scope);
            Built built = def.builder().build(scope, filters);
            tmp = Files.createTempFile("qm-export-", "." + job.format().extension());
            long rows;
            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(tmp))) {
                ReportWriter w = job.format().open(out);
                w.begin(def.title(), filters.describe(), def.columns());
                rows = reports.stream(def, built, w);
                w.finish();
            }
            storedKey = UUID.randomUUID() + "." + job.format().extension();
            try (InputStream in = Files.newInputStream(tmp)) {
                storage.save(storedKey, in);
            }
            long size = Files.size(tmp);
            Instant expires = Instant.now().plus(Duration.ofDays(retentionDays));
            jdbc.update("update export_job set status = 'DONE', row_count = ?, storage_key = ?, size_bytes = ?, finished_at = now(), expires_at = ?, error = null where id = ?",
                    rows, storedKey, size, java.sql.Timestamp.from(expires), job.id());
            notifyReady(job, def, rows, expires);
        } catch (Exception e) {
            log.error("Export job {} failed: {}", job.id(), e.getClass().getSimpleName());
            if (storedKey != null) storage.delete(storedKey);
            jdbc.update("update export_job set status = 'FAILED', finished_at = now(), error = ? where id = ?",
                    "The report could not be prepared (" + e.getClass().getSimpleName() + "). Ask for it again.", job.id());
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (java.io.IOException ignored) {
                    // a temporary file the system will remove
                }
            }
        }
    }

    private void notifyReady(Claimed job, ReportDef def, long rows, Instant expires) {
        try {
            List<Map<String, Object>> u = jdbc.queryForList("select first_name, username, email, is_active from users where user_id = ?", job.userId());
            if (u.isEmpty()) return;
            String email = (String) u.get(0).get("email");
            if (email == null || !EmailService.isValidAddress(email) || !Boolean.TRUE.equals(u.get(0).get("is_active"))) return;
            String first = (String) u.get(0).get("first_name");
            String name = first == null || first.isBlank() ? (String) u.get(0).get("username") : first.trim();
            mail.queue("export-ready", () -> emails.queue(new EmailRequest("export-ready", Map.of("recipientName", name, "reportTitle", def.title(), "formatText", job.format().label(),
                    "rowCountText", String.format("%,d", rows) + (rows == 1 ? " row" : " rows"),
                    "expiresOn", LocalDate.ofInstant(expires, ReportFilters.IST).toString(), "exportsLink", publicBaseUrl + "/exports"),
                    email, name, null, job.userId(), "export-ready:" + job.id())));
        } catch (RuntimeException e) {
            log.warn("The export-ready email of job {} could not be queued: {}", job.id(), e.getClass().getSimpleName());
        }
    }

    // ---------------------------------------------------------------- clean-up (hourly)

    @Override
    public String name() {
        return "export-cleanup";
    }

    @Override
    public void run() {
        cleanUp();
    }

    /** Removes the files of finished exports whose 7 days are over and marks them EXPIRED. @return how many were expired */
    public int cleanUp() {
        List<Map<String, Object>> due = jdbc.queryForList("select id, storage_key from export_job where status = 'DONE' and expires_at < now() limit 500");
        for (Map<String, Object> d : due) {
            String key = (String) d.get("storage_key");
            if (key != null) storage.delete(key);
            jdbc.update("update export_job set status = 'EXPIRED', storage_key = null where id = ?", ((Number) d.get("id")).longValue());
        }
        return due.size();
    }
}
