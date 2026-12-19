package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.reports.ExportService;
import com.project.quizmasterbackend.reports.ReportFilters;
import com.project.quizmasterbackend.reports.ReportFormat;
import com.project.quizmasterbackend.reports.ReportService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * Reports for every signed-in role. What each role may run, and which rows it sees, is decided in the service from the token and the database
 * (never from a parameter): GET /api/reports lists the reports of the caller; the filters below can only narrow the caller's own scope.
 * A report of up to 5,000 rows is returned as a file at once; a larger one is queued (202) and shows up in GET /api/exports.
 */
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reports;
    private final ExportService exports;

    public ReportController(ReportService reports, ExportService exports) {
        this.reports = reports;
        this.exports = exports;
    }

    @GetMapping
    public List<ReportService.CatalogEntry> catalog() {
        return reports.catalog();
    }

    @GetMapping("/{key}")
    public ReportService.Page page(@PathVariable String key,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   @RequestParam(required = false) Long organisationId, @RequestParam(required = false) Long departmentId,
                                   @RequestParam(required = false) Long teacherId, @RequestParam(required = false) Long quizId,
                                   @RequestParam(required = false) Long categoryId, @RequestParam(required = false) String status,
                                   @RequestParam(required = false) Long studentId, @RequestParam(required = false) String gateway,
                                   @RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        ReportFilters f = new ReportFilters(from, to, organisationId, departmentId, teacherId, quizId, categoryId, status, studentId, gateway);
        return reports.page(key, f, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/{key}/export")
    public ResponseEntity<?> export(@PathVariable String key, @RequestParam String format,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                    @RequestParam(required = false) Long organisationId, @RequestParam(required = false) Long departmentId,
                                    @RequestParam(required = false) Long teacherId, @RequestParam(required = false) Long quizId,
                                    @RequestParam(required = false) Long categoryId, @RequestParam(required = false) String status,
                                    @RequestParam(required = false) Long studentId, @RequestParam(required = false) String gateway) {
        ReportFilters f = new ReportFilters(from, to, organisationId, departmentId, teacherId, quizId, categoryId, status, studentId, gateway);
        ExportService.Outcome out = exports.export(key, f, ReportFormat.parse(format));
        if (out.job() != null) {
            return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore()).body(out.job());
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(out.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(out.format().contentType()))
                .contentLength(out.bytes().length)
                .body(out.bytes());
    }
}
