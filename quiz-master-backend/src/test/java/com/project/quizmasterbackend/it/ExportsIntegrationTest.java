package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.project.quizmasterbackend.reports.ExportJobService;
import com.project.quizmasterbackend.reports.ExportService;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 13 exports: the three file types for real (CSV with its guard, Excel opened with POI, PDF read back), who may export what, and the
 * background jobs of big reports: queue, run, download by the owner only, the email, the 7-day expiry, failure and recovery.
 */
class ExportsIntegrationTest extends ReportsTestBase {

    @Autowired ExportService exports;
    @Autowired ExportJobService jobs;

    ExportService exportTarget;

    @BeforeAll
    void world() throws Exception {
        buildWorld();
        exportTarget = (ExportService) AopProxyUtils.getSingletonTarget(exports);
        if (exportTarget == null) exportTarget = exports;
        // a student name that a spreadsheet would run as a formula
        jdbc.update("update users set first_name = '=HYPERLINK(\"http://evil.example\")' where user_id = ?", sA2.id());
    }

    @AfterEach
    void putTheLimitsBack() {
        ReflectionTestUtils.setField(exportTarget, "directMaxRows", 5000L);
        ReflectionTestUtils.setField(exportTarget, "maxRows", 250000L);
        ReflectionTestUtils.setField(exportTarget, "pdfMaxRows", 20000L);
    }

    String today() {
        return LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
    }

    MockHttpServletResponse file(String token, String url, int status) throws Exception {
        MockHttpServletResponse res = raw(token, url);
        assertThat(res.getStatus()).as("GET %s -> %s", url, res.getContentAsString()).isEqualTo(status);
        return res;
    }

    /** Runs the job runner until the job is no longer waiting (other queued jobs of earlier runs are taken first). */
    String drain(long id) {
        for (int i = 0; i < 40; i++) {
            String status = jdbc.queryForObject("select status from export_job where id = ?", String.class, id);
            if (!status.equals("QUEUED") && !status.equals("RUNNING")) return status;
            jobs.runOnce();
        }
        throw new AssertionError("job " + id + " never finished");
    }

    long queue(String token, String report, String format, String qs) throws Exception {
        ReflectionTestUtils.setField(exportTarget, "directMaxRows", -1L);
        try {
            JsonNode job = get(token, "/api/reports/" + report + "/export?format=" + format + q(qs), 202);
            return job.get("id").asLong();
        } finally {
            ReflectionTestUtils.setField(exportTarget, "directMaxRows", 5000L);
        }
    }

    // ------------------------------------------------------------------ the three file types

    @Test
    void csvIsUtf8WithBomHeaderAndNoFormulaCanRun() throws Exception {
        MockHttpServletResponse res = file(a.admin().token(), "/api/reports/results/export?format=csv", 200);
        assertThat(res.getContentType()).isEqualTo("text/csv;charset=UTF-8");
        assertThat(res.getHeader("Content-Disposition")).contains("attachment").contains("results-" + today() + ".csv");
        assertThat(res.getHeader("Cache-Control")).contains("no-store");
        assertThat(res.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        byte[] bytes = res.getContentAsByteArray();
        assertThat(bytes[0] & 0xFF).isEqualTo(0xEF);
        assertThat(bytes[1] & 0xFF).isEqualTo(0xBB);
        assertThat(bytes[2] & 0xFF).isEqualTo(0xBF);
        String text = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        String[] lines = text.split("\r\n");
        assertThat(lines[0]).startsWith("Date,College,Quiz,Student,Username");
        assertThat(lines).as("header and six results").hasSize(7);
        assertThat(text).contains(sA1.username()).contains(sA3.username()).doesNotContain(sB.username());
        assertThat(text).as("the formula in a name is made harmless").doesNotContain(",=HYPERLINK").doesNotContain(",\"=HYPERLINK").contains("'=HYPERLINK");
        for (String line : lines) assertThat(line.length()).isGreaterThan(10);
    }

    @Test
    void excelOpensWithTheHeaderFrozenAndRealDates() throws Exception {
        MockHttpServletResponse res = file(a.admin().token(), "/api/reports/results/export?format=xlsx", 200);
        assertThat(res.getContentType()).isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertThat(res.getHeader("Content-Disposition")).contains("results-" + today() + ".xlsx");
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(res.getContentAsByteArray()))) {
            Sheet sheet = book.getSheet("Results");
            assertThat(sheet.getLastRowNum()).isEqualTo(6);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Date");
            assertThat(sheet.getPaneInformation()).isNotNull();
            assertThat(DateUtil.isCellDateFormatted(sheet.getRow(1).getCell(0))).isTrue();
            assertThat(sheet.getRow(1).getCell(0).getLocalDateTimeCellValue().toLocalDate().toString()).isEqualTo(today());
            // percentage is a number, not text
            int pct = -1;
            for (int c = 0; c < sheet.getRow(0).getLastCellNum(); c++) if (sheet.getRow(0).getCell(c).getStringCellValue().equals("Percentage")) pct = c;
            assertThat(sheet.getRow(1).getCell(pct).getNumericCellValue()).isBetween(0.0, 100.0);
        }
    }

    @Test
    void pdfIsALandscapeTableWithTitleFiltersAndPageNumbers() throws Exception {
        MockHttpServletResponse res = file(a.admin().token(), "/api/reports/results-by-quiz/export?format=pdf&from=" + today(), 200);
        assertThat(res.getContentType()).isEqualTo("application/pdf");
        assertThat(res.getHeader("Content-Disposition")).contains("results-by-quiz-" + today() + ".pdf");
        byte[] pdf = res.getContentAsByteArray();
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        PdfReader reader = new PdfReader(pdf);
        try {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertThat(text).contains("Results by quiz").contains("From " + today()).contains("Generated").contains("Page 1").contains(quizA).contains(quizR);
            assertThat(reader.getPageSizeWithRotation(1).getWidth()).isGreaterThan(reader.getPageSizeWithRotation(1).getHeight());
        } finally {
            reader.close();
        }
    }

    @Test
    void everyReportCanBeExportedInEveryFormat() throws Exception {
        // narrowed to the test world so each stays below the direct limit
        Map<String, String> scope = new java.util.LinkedHashMap<>();
        scope.put("results", "organisationId=" + a.id());
        scope.put("results-by-quiz", "organisationId=" + a.id());
        scope.put("results-by-department", "organisationId=" + a.id());
        scope.put("results-by-teacher", "organisationId=" + a.id());
        scope.put("student-history", "organisationId=" + a.id());
        scope.put("attempts-integrity", "organisationId=" + a.id());
        scope.put("payments", "quizId=" + quizC2);
        scope.put("earnings", "quizId=" + quizC2);
        scope.put("learning-content", "organisationId=" + a.id());
        scope.put("users", "organisationId=" + a.id());
        scope.put("emails", "organisationId=" + a.id());
        for (Map.Entry<String, String> e : scope.entrySet()) {
            for (String format : e.getKey().equals("results") || e.getKey().startsWith("payments") || e.getKey().equals("users") ? new String[]{"csv", "xlsx", "pdf"} : new String[]{"csv"}) {
                MockHttpServletResponse res = file(adminToken, "/api/reports/" + e.getKey() + "/export?format=" + format + "&" + e.getValue(), 200);
                assertThat(res.getContentAsByteArray().length).as("%s as %s", e.getKey(), format).isGreaterThan(50);
            }
        }
    }

    // ------------------------------------------------------------------ who may export

    @Test
    void anExportHoldsOnlyWhatTheCallerMayRead() throws Exception {
        String teacher = new String(file(tA1.token(), "/api/reports/results/export?format=csv", 200).getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(teacher).contains(sA1.username()).contains(sA3.username()).doesNotContain(sA2.username()).doesNotContain(sB.username());
        String student = new String(file(sA1.token(), "/api/reports/results/export?format=csv", 200).getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(student).contains(sA1.username()).doesNotContain(sA3.username()).doesNotContain(sA2.username());
        String creator = new String(file(c1.token(), "/api/reports/results/export?format=csv", 200).getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(creator).contains(u1.username()).doesNotContain(sA1.username());

        assertThat(code(get(sA1.token(), "/api/reports/users/export?format=csv", 403))).isEqualTo("REPORT_NOT_ALLOWED");
        assertThat(code(get(a.admin().token(), "/api/reports/payments/export?format=csv", 403))).isEqualTo("REPORT_NOT_ALLOWED");
        assertThat(code(get(a.admin().token(), "/api/reports/results/export?format=csv&organisationId=" + b.id(), 403))).isEqualTo("FILTER_NOT_ALLOWED");
        assertThat(code(get(a.admin().token(), "/api/reports/results/export?format=doc", 400))).isEqualTo("VALIDATION_FAILED");
        get(a.admin().token(), "/api/reports/results/export", 400);
        get(null, "/api/reports/results/export?format=csv", 401);
        get(a.admin().token(), "/api/reports/nothing/export?format=csv", 404);
    }

    @Test
    void tooBigAReportIsRefusedWithAClearMessage() throws Exception {
        ReflectionTestUtils.setField(exportTarget, "maxRows", 2L);
        JsonNode tooBig = get(a.admin().token(), "/api/reports/results/export?format=csv", 400);
        assertThat(code(tooBig)).isEqualTo("EXPORT_TOO_LARGE");
        assertThat(tooBig.at("/error/message").asText()).contains("more than 2 rows").contains("filters");
        ReflectionTestUtils.setField(exportTarget, "maxRows", 250000L);
        ReflectionTestUtils.setField(exportTarget, "pdfMaxRows", 3L);
        JsonNode pdf = get(a.admin().token(), "/api/reports/results/export?format=pdf", 400);
        assertThat(code(pdf)).isEqualTo("EXPORT_TOO_LARGE");
        assertThat(pdf.at("/error/message").asText()).contains("PDF");
        file(a.admin().token(), "/api/reports/results/export?format=csv", 200);
    }

    // ------------------------------------------------------------------ background jobs

    @Test
    void aBigReportBecomesAJobThatOnlyItsOwnerCanDownloadOnceItIsReady() throws Exception {
        String teacherToken = tA1.token();
        long id = queue(teacherToken, "results", "csv", "");
        JsonNode queued = get(teacherToken, "/api/exports/" + id, 200);
        assertThat(queued.get("status").asText()).isEqualTo("QUEUED");
        assertThat(queued.get("format").asText()).isEqualTo("CSV");
        assertThat(queued.get("reportKey").asText()).isEqualTo("results");
        assertThat(queued.get("reportTitle").asText()).isEqualTo("Results");
        assertThat(queued.get("downloadUrl").isNull()).isTrue();
        assertThat(count("select count(*) from audit_log where action = 'EXPORT_REQUESTED' and target_id = ?", id)).isEqualTo(1);
        assertThat(code(get(teacherToken, "/api/exports/" + id + "/download", 409))).isEqualTo("EXPORT_NOT_READY");

        // nobody else can see it, ask for it or list it
        assertThat(code(get(sA1.token(), "/api/exports/" + id, 404))).isEqualTo("NOT_FOUND");
        get(sA1.token(), "/api/exports/" + id + "/download", 404);
        get(a.admin().token(), "/api/exports/" + id, 404);
        get(adminToken, "/api/exports/" + id + "/download", 404);
        get(null, "/api/exports/" + id, 401);
        get(null, "/api/exports/" + id + "/download", 401);
        for (JsonNode item : get(sA1.token(), "/api/exports", 200).get("items")) assertThat(item.get("id").asLong()).isNotEqualTo(id);
        assertThat(get(teacherToken, "/api/exports", 200).get("items").get(0).get("id").asLong()).isEqualTo(id);

        assertThat(drain(id)).isEqualTo("DONE");
        JsonNode done = get(teacherToken, "/api/exports/" + id, 200);
        assertThat(done.get("status").asText()).isEqualTo("DONE");
        assertThat(done.get("rowCount").asLong()).isEqualTo(5);
        assertThat(done.get("sizeBytes").asLong()).isGreaterThan(100);
        assertThat(done.get("downloadUrl").asText()).isEqualTo("/api/exports/" + id + "/download");
        assertThat(count("select count(*) from export_job where id = ? and expires_at > now() + interval '6 days 23 hours' and expires_at < now() + interval '7 days 1 hour'", id)).isEqualTo(1);

        MockHttpServletResponse res = file(teacherToken, "/api/exports/" + id + "/download", 200);
        assertThat(res.getHeader("Content-Disposition")).contains("results-" + today() + ".csv");
        String text = new String(res.getContentAsByteArray(), 3, res.getContentAsByteArray().length - 3, StandardCharsets.UTF_8);
        assertThat(text).contains(sA1.username()).contains(sA3.username()).doesNotContain(sA2.username()).doesNotContain(sB.username());
        get(sA1.token(), "/api/exports/" + id + "/download", 404);
        get(adminToken, "/api/exports/" + id + "/download", 404);
        get(null, "/api/exports/" + id + "/download", 401);

        // the person is told by email, once
        assertThat(mails("export-ready", tA1.username() + "@example.test")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select body_text from email_outbox where template = 'export-ready' and to_address = ?", String.class, tA1.username() + "@example.test"))
                .contains("Results").contains("CSV").contains("5 rows");
    }

    @Test
    void excelAndPdfJobsProduceRealFiles() throws Exception {
        long x = queue(a.admin().token(), "results", "xlsx", "");
        long p = queue(a.admin().token(), "results-by-quiz", "pdf", "");
        assertThat(drain(x)).isEqualTo("DONE");
        assertThat(drain(p)).isEqualTo("DONE");
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(file(a.admin().token(), "/api/exports/" + x + "/download", 200).getContentAsByteArray()))) {
            assertThat(book.getSheetAt(0).getLastRowNum()).isEqualTo(6);
        }
        MockHttpServletResponse res = file(a.admin().token(), "/api/exports/" + p + "/download", 200);
        assertThat(res.getContentType()).isEqualTo("application/pdf");
        assertThat(new PdfTextExtractor(new PdfReader(res.getContentAsByteArray())).getTextFromPage(1)).contains("Results by quiz").contains(quizA);
        assertThat(get(a.admin().token(), "/api/exports?limit=1", 200).get("items")).hasSize(1);
    }

    @Test
    void anExpiredExportIsGoneAndItsFileIsRemovedByTheCleanUp() throws Exception {
        long id = queue(b.admin().token(), "results", "csv", "");
        assertThat(drain(id)).isEqualTo("DONE");
        String key = jdbc.queryForObject("select storage_key from export_job where id = ?", String.class, id);
        assertThat(key).endsWith(".csv");
        jdbc.update("update export_job set expires_at = now() - interval '1 hour' where id = ?", id);

        assertThat(get(b.admin().token(), "/api/exports/" + id, 200).get("status").asText()).as("expired even before the clean-up has run").isEqualTo("EXPIRED");
        assertThat(code(get(b.admin().token(), "/api/exports/" + id + "/download", 410))).isEqualTo("EXPORT_EXPIRED");
        assertThat(jobs.cleanUp()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("select status from export_job where id = ?", String.class, id)).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("select storage_key from export_job where id = ?", String.class, id)).isNull();
        assertThat(code(get(b.admin().token(), "/api/exports/" + id + "/download", 410))).isEqualTo("EXPORT_EXPIRED");
        assertThat(jobs.cleanUp()).as("nothing left to clean").isZero();
        assertThat(jobs.name()).isEqualTo("export-cleanup");
    }

    @Test
    void aJobThatCannotRunFailsWithAShortReasonAndAStuckOneRunsAgain() throws Exception {
        long bad = queue(tB.token(), "results", "csv", "");
        jdbc.update("update export_job set report_key = 'nothing' where id = ?", bad);
        assertThat(drain(bad)).isEqualTo("FAILED");
        JsonNode failed = get(tB.token(), "/api/exports/" + bad, 200);
        assertThat(failed.get("status").asText()).isEqualTo("FAILED");
        assertThat(failed.get("error").asText()).contains("could not be prepared").doesNotContain("Exception:").doesNotContain("\n");
        assertThat(code(get(tB.token(), "/api/exports/" + bad + "/download", 409))).isEqualTo("EXPORT_FAILED");

        long stuck = queue(tB.token(), "results-by-quiz", "csv", "");
        jdbc.update("update export_job set status = 'RUNNING', started_at = now() - interval '2 hours' where id = ?", stuck);
        assertThat(drain(stuck)).as("a job left running by a crash is queued again").isEqualTo("DONE");
        long recent = queue(tB.token(), "results-by-quiz", "csv", "");
        jdbc.update("update export_job set status = 'RUNNING', started_at = now() where id = ?", recent);
        jobs.runOnce();
        assertThat(jdbc.queryForObject("select status from export_job where id = ?", String.class, recent)).as("a job that is running now is left alone").isEqualTo("RUNNING");
        jdbc.update("update export_job set status = 'FAILED', error = 'test' where id = ?", recent);
    }

    @Test
    void aPersonCannotKeepMoreThanThreeExportsWaiting() throws Exception {
        Creator own = newCreator();
        // the creator needs a quiz of their own to have rows; the limit is checked before any rows matter
        publishedPaid(own.token(), "Limit quiz " + uniq("lq"), 0);
        long first = queue(own.token(), "results", "csv", "");
        queue(own.token(), "results", "xlsx", "");
        queue(own.token(), "results", "pdf", "");
        ReflectionTestUtils.setField(exportTarget, "directMaxRows", -1L);
        JsonNode refused = get(own.token(), "/api/reports/results/export?format=csv", 429);
        assertThat(code(refused)).isEqualTo("TOO_MANY_EXPORTS");
        assertThat(count("select count(*) from export_job where user_id = ?", own.userId())).isEqualTo(3);
        assertThat(drain(first)).isEqualTo("DONE");
        // one finished: there is room again
        long again = get(own.token(), "/api/reports/results/export?format=csv", 202).get("id").asLong();
        assertThat(drain(again)).isEqualTo("DONE");
        for (JsonNode item : get(own.token(), "/api/exports?limit=2", 200).get("items")) assertThat(item.get("status").asText()).isNotEqualTo("QUEUED");
        JsonNode page = get(own.token(), "/api/exports?limit=2", 200);
        assertThat(page.get("items")).hasSize(2);
        assertThat(page.get("nextCursor").isNull()).isFalse();
        JsonNode next = get(own.token(), "/api/exports?limit=2&cursor=" + page.get("nextCursor").asText(), 200);
        assertThat(next.get("items").size()).isBetween(1, 2);
        List<Long> seen = new java.util.ArrayList<>();
        page.get("items").forEach(i -> seen.add(i.get("id").asLong()));
        next.get("items").forEach(i -> assertThat(seen).doesNotContain(i.get("id").asLong()));
        for (int i = 0; i < 20 && count("select count(*) from export_job where user_id = ? and status in ('QUEUED', 'RUNNING')", own.userId()) > 0; i++) jobs.runOnce();
    }
}
