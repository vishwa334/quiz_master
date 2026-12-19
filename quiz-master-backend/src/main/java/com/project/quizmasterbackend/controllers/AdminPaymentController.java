package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.payments.AdminPaymentService;
import com.project.quizmasterbackend.payments.CommissionService;
import com.project.quizmasterbackend.payments.GatewayType;
import com.project.quizmasterbackend.payments.PaymentAccess;
import com.project.quizmasterbackend.payments.PaymentStatus;
import com.project.quizmasterbackend.payments.PaymentViews;
import com.project.quizmasterbackend.payments.RefundService;
import com.project.quizmasterbackend.payments.RefundStatus;
import com.project.quizmasterbackend.support.CsvResponses;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Platform admin: payments, refunds, commission, finance summary and settlements. Every change is audited by the services. */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminPaymentController {

    private final AdminPaymentService payments;
    private final RefundService refunds;
    private final CommissionService commission;

    public AdminPaymentController(AdminPaymentService payments, RefundService refunds, CommissionService commission) {
        this.payments = payments;
        this.refunds = refunds;
        this.commission = commission;
    }

    @GetMapping("/payments")
    public CursorPage<PaymentViews.AdminPaymentView> list(@RequestParam(required = false) PaymentStatus status,
                                                          @RequestParam(required = false) GatewayType gateway,
                                                          @RequestParam(required = false) Long cursor,
                                                          @RequestParam(required = false) Integer limit) {
        return payments.list(status, gateway, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/payments/export.csv")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) PaymentStatus status, @RequestParam(required = false) GatewayType gateway,
                                         @RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        return CsvResponses.csv(payments.exportCsv(status, gateway, from, to), "payments.csv");
    }

    @GetMapping("/payments/{ref}")
    public PaymentViews.AdminPaymentView get(@PathVariable String ref) {
        return payments.get(ref);
    }

    @PostMapping("/payments/{ref}/refund")
    public PaymentViews.AdminRefundView directRefund(@PathVariable String ref, @RequestBody(required = false) PaymentViews.DirectRefund body) {
        PaymentViews.DirectRefund b = body == null ? new PaymentViews.DirectRefund(null, null, null) : body;
        return refunds.directRefund(ref, b.amountPaise(), b.note(), Boolean.TRUE.equals(b.overrideAfterAttempt()), PaymentAccess.userId());
    }

    @GetMapping("/refunds")
    public CursorPage<PaymentViews.AdminRefundView> refundQueue(@RequestParam(required = false) RefundStatus status,
                                                                @RequestParam(required = false) Long cursor,
                                                                @RequestParam(required = false) Integer limit) {
        return refunds.list(status, cursor, CursorPaging.limit(limit));
    }

    @PostMapping("/refunds/{id}/approve")
    public PaymentViews.AdminRefundView approve(@PathVariable long id, @RequestBody(required = false) PaymentViews.RefundDecision body) {
        PaymentViews.RefundDecision b = body == null ? new PaymentViews.RefundDecision(null, null, null) : body;
        return refunds.approve(id, b.amountPaise(), b.note(), Boolean.TRUE.equals(b.overrideAfterAttempt()), PaymentAccess.userId());
    }

    @PostMapping("/refunds/{id}/reject")
    public PaymentViews.AdminRefundView reject(@PathVariable long id, @RequestBody(required = false) PaymentViews.RefundRejection body) {
        return refunds.reject(id, body == null ? null : body.note(), PaymentAccess.userId());
    }

    @GetMapping("/finance/summary")
    public PaymentViews.FinanceSummary finance(@RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        return payments.finance(from, to);
    }

    @GetMapping("/settlements")
    public CursorPage<PaymentViews.SettlementView> settlements(@RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return payments.settlements(cursor, CursorPaging.limit(limit));
    }

    // ---------------------------------------------------------------- commission

    @GetMapping("/commission/default")
    public PaymentViews.CommissionView defaultRate() {
        return commission.defaultView();
    }

    @PutMapping("/commission/default")
    public PaymentViews.CommissionView setDefault(@RequestBody PaymentViews.CommissionRequest body) {
        return commission.setDefault(body == null ? null : body.ratePercent(), PaymentAccess.userId());
    }

    @GetMapping("/commission/creators")
    public CursorPage<PaymentViews.CommissionView> overrides(@RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return commission.overrides(cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/commission/creators/{userId}")
    public PaymentViews.CommissionView override(@PathVariable long userId) {
        return commission.overrideView(userId);
    }

    @PutMapping("/commission/creators/{userId}")
    public PaymentViews.CommissionView setOverride(@PathVariable long userId, @RequestBody PaymentViews.CommissionRequest body) {
        return commission.setOverride(userId, body == null ? null : body.ratePercent(), PaymentAccess.userId());
    }

    @DeleteMapping("/commission/creators/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeOverride(@PathVariable long userId) {
        commission.removeOverride(userId, PaymentAccess.userId());
    }
}
