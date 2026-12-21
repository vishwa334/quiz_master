package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.payments.CheckoutService;
import com.project.quizmasterbackend.payments.PaymentService;
import com.project.quizmasterbackend.payments.PaymentViews;
import com.project.quizmasterbackend.payments.ReceiptService;
import com.project.quizmasterbackend.payments.RefundService;
import com.project.quizmasterbackend.payments.PaymentAccess;
import com.project.quizmasterbackend.services.ResultCardService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Buying a quiz and reading your own payments. A payment of someone else is a 404 (an admin may read any). */
@RestController
public class PaymentController {

    private final CheckoutService checkout;
    private final PaymentService payments;
    private final ReceiptService receipts;
    private final RefundService refunds;

    public PaymentController(CheckoutService checkout, PaymentService payments, ReceiptService receipts, RefundService refunds) {
        this.checkout = checkout;
        this.payments = payments;
        this.receipts = receipts;
        this.refunds = refunds;
    }

    /** Public: which gateway is active, so the quiz page can show a DEMO badge. */
    @GetMapping("/api/public/payments/config")
    public PaymentViews.Config config() {
        return checkout.config();
    }

    @PostMapping("/api/quizzes/{quizId}/checkout")
    @PreAuthorize("isAuthenticated()")
    public PaymentViews.Checkout checkout(@PathVariable long quizId) {
        return checkout.checkout(quizId);
    }

    @PostMapping("/api/payments/demo/{ref}/complete")
    @PreAuthorize("isAuthenticated()")
    public PaymentViews.PaymentView completeDemo(@PathVariable String ref) {
        return payments.completeDemo(ref, PaymentAccess.userId());
    }

    @GetMapping("/api/payments/{ref}")
    @PreAuthorize("isAuthenticated()")
    public PaymentViews.PaymentView get(@PathVariable String ref) {
        return payments.get(ref, PaymentAccess.userId(), PaymentAccess.admin());
    }

    @GetMapping("/api/me/payments")
    @PreAuthorize("isAuthenticated()")
    public CursorPage<PaymentViews.PaymentView> mine(@RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return payments.mine(PaymentAccess.userId(), cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/api/payments/{ref}/receipt.pdf")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<byte[]> receipt(@PathVariable String ref) {
        ResultCardService.Pdf file = receipts.pdf(ref, PaymentAccess.userId(), PaymentAccess.admin());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(file.bytes().length)
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(file.fileName()).build().toString())
                .body(file.bytes());
    }

    @PostMapping("/api/payments/{ref}/refund-requests")
    @PreAuthorize("isAuthenticated()")
    public PaymentViews.RefundView requestRefund(@PathVariable String ref, @RequestBody PaymentViews.RefundRequest body) {
        return refunds.request(ref, PaymentAccess.userId(), body == null ? null : body.reason());
    }
}
