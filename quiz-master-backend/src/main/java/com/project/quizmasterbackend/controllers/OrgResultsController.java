package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CertificateBulkView;
import com.project.quizmasterbackend.dto.CertificateView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ExamRequests;
import com.project.quizmasterbackend.dto.ReasonRequest;
import com.project.quizmasterbackend.dto.ResultSummaryView;
import com.project.quizmasterbackend.dto.StudentResultItem;
import com.project.quizmasterbackend.services.CertificateService;
import com.project.quizmasterbackend.services.ResultStatsService;
import com.project.quizmasterbackend.support.CsvResponses;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * Staff results: quiz summary and CSV, a student's results, and certificates. The same scope as the attempts list: a college admin the
 * college, a teacher the students of their departments, a creator their workspace, the platform admin the platform's quizzes. Outside
 * the scope is a 404.
 */
@RestController
@RequestMapping("/api/org")
@PreAuthorize(OrgQuizController.STAFF)
public class OrgResultsController {

    private final ResultStatsService stats;
    private final CertificateService certificates;

    public OrgResultsController(ResultStatsService stats, CertificateService certificates) {
        this.stats = stats;
        this.certificates = certificates;
    }

    @GetMapping("/quizzes/{quizId}/results/summary")
    public ResultSummaryView summary(@PathVariable long quizId) {
        return stats.summary(quizId);
    }

    /** Streamed page by page; nothing is sent when the quiz is outside the caller's scope. */
    @GetMapping("/quizzes/{quizId}/results.csv")
    public void csv(@PathVariable long quizId, HttpServletResponse response) throws IOException {
        stats.exportCsv(quizId, fileName -> {
            response.setContentType(CsvResponses.CSV.toString());
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            response.setHeader(HttpHeaders.PRAGMA, "no-cache");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName).build().toString());
            try {
                return response.getOutputStream();
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    @GetMapping("/students/{userId}/results")
    public CursorPage<StudentResultItem> studentResults(@PathVariable long userId, @RequestParam(required = false) Long cursor,
                                                        @RequestParam(required = false) Integer limit) {
        return stats.studentResults(userId, cursor, CursorPaging.limit(limit));
    }

    @PostMapping("/attempts/{id}/certificate")
    public CertificateView issue(@PathVariable long id) {
        return certificates.issue(id);
    }

    @PostMapping("/quizzes/{quizId}/certificates")
    public CertificateBulkView issueMany(@PathVariable long quizId, @RequestBody ExamRequests.IssueCertificatesRequest request) {
        return certificates.issueMany(quizId, request == null ? null : request.attemptIds());
    }

    @PostMapping("/certificates/{id}/revoke")
    public CertificateView revoke(@PathVariable long id, @RequestBody(required = false) ReasonRequest request) {
        return certificates.revoke(id, request == null ? null : request.reason());
    }
}
