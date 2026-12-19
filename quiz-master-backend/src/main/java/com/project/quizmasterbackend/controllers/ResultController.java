package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CertificateView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ResultCardView;
import com.project.quizmasterbackend.dto.ReviewView;
import com.project.quizmasterbackend.services.CertificateService;
import com.project.quizmasterbackend.services.ResultCardService;
import com.project.quizmasterbackend.services.ReviewService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Results for the signed-in person: the result card (JSON and PDF), the answer review, and certificates. A student reaches their own
 * published results; staff reach attempts inside their scope. Anyone else gets a 404.
 */
@RestController
@PreAuthorize("isAuthenticated()")
public class ResultController {

    private final ResultCardService cards;
    private final ReviewService reviews;
    private final CertificateService certificates;

    public ResultController(ResultCardService cards, ReviewService reviews, CertificateService certificates) {
        this.cards = cards;
        this.reviews = reviews;
        this.certificates = certificates;
    }

    @GetMapping("/api/attempts/{id}/result-card")
    public ResultCardView card(@PathVariable long id) {
        return cards.card(id);
    }

    @GetMapping("/api/attempts/{id}/result-card.pdf")
    public ResponseEntity<byte[]> cardPdf(@PathVariable long id) {
        return pdf(cards.pdf(id));
    }

    @GetMapping("/api/attempts/{id}/review")
    public ReviewView review(@PathVariable long id) {
        return reviews.review(id);
    }

    @GetMapping("/api/me/certificates")
    public CursorPage<CertificateView> myCertificates(@RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return certificates.mine(cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/api/certificates/{id}.pdf")
    public ResponseEntity<byte[]> certificatePdf(@PathVariable long id) {
        return pdf(certificates.pdf(id));
    }

    private static ResponseEntity<byte[]> pdf(ResultCardService.Pdf file) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(file.bytes().length)
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(file.fileName()).build().toString())
                .body(file.bytes());
    }
}
