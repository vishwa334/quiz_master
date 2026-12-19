package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.payments.EarningsService;
import com.project.quizmasterbackend.payments.PaymentAccess;
import com.project.quizmasterbackend.payments.PaymentViews;
import com.project.quizmasterbackend.payments.PayoutService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** The creator's own earnings and payout account (token workspace role CREATOR). */
@RestController
@RequestMapping("/api/creator")
@PreAuthorize("hasAuthority('ORG_CREATOR')")
public class CreatorPaymentController {

    private final EarningsService earnings;
    private final PayoutService payouts;

    public CreatorPaymentController(EarningsService earnings, PayoutService payouts) {
        this.earnings = earnings;
        this.payouts = payouts;
    }

    @GetMapping("/earnings/summary")
    public PaymentViews.EarningsSummary summary() {
        return earnings.summary(PaymentAccess.userId());
    }

    @GetMapping("/earnings")
    public CursorPage<PaymentViews.EarningView> list(@RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return earnings.list(PaymentAccess.userId(), cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/payout-account")
    public PaymentViews.PayoutAccountView account() {
        return payouts.view(PaymentAccess.userId());
    }

    @PostMapping("/payout-account/onboarding-link")
    public PaymentViews.OnboardingView onboarding() {
        return payouts.startOnboarding(PaymentAccess.userId());
    }
}
