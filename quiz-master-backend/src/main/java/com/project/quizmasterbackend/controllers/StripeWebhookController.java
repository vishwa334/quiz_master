package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.payments.StripeWebhookService;
import com.project.quizmasterbackend.services.PublicRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

/**
 * The payment gateway's webhook (public: it is authenticated by its signature, checked against the raw body). Answers 200 for a new event
 * and for a repeated one, 400 for a bad signature, 404 when Stripe is not the active gateway.
 */
@RestController
public class StripeWebhookController {

    private final StripeWebhookService webhook;
    private final PublicRateLimiter limiter;

    public StripeWebhookController(StripeWebhookService webhook, PublicRateLimiter limiter) {
        this.webhook = webhook;
        this.limiter = limiter;
    }

    @PostMapping("/api/payments/stripe/webhook")
    public ResponseEntity<Map<String, Object>> receive(@RequestBody byte[] rawBody,
                                                       @RequestHeader(value = "Stripe-Signature", required = false) String signature,
                                                       HttpServletRequest request) {
        limiter.check("stripe-webhook:" + request.getRemoteAddr(), 600, Duration.ofMinutes(1));
        boolean fresh = webhook.handle(rawBody, signature);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("received", true, "duplicate", !fresh));
    }
}
