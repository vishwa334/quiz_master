package com.project.quizmasterbackend.payments;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Everything the application needs from a payment provider, so the real Stripe code lives in one class ({@link StripeGateway}) and
 * everything else (and every test) uses this interface. {@link DemoGateway} moves no money. Implementations never log secrets or full
 * payloads, and report a provider problem as {@link GatewayException}.
 */
public interface PaymentGateway {

    GatewayType type();

    /** Creates the hosted checkout for a payment. DEMO returns no url (the buyer confirms with POST /api/payments/demo/{ref}/complete). */
    CheckoutSession createCheckout(CheckoutRequest request);

    /** The provider's id of the session when it is cancelled (used when an old open checkout is replaced); no-op when nothing to do. */
    default void expireCheckout(String sessionId) {
    }

    /** Verifies the signature of a webhook body and returns the event; throws {@link InvalidSignatureException} when it does not match. */
    GatewayEvent verifyWebhook(byte[] rawBody, String signatureHeader);

    /** Refunds part or all of a payment at the provider. */
    RefundResult refund(RefundCommand command);

    /** Creates the creator's connected (Express) account and returns its id. */
    String createConnectedAccount(String email, long sellerUserId);

    /** The hosted onboarding (KYC) page address for the account. */
    String onboardingLink(String accountId, String returnUrl, String refreshUrl);

    /** The account's current capability flags. */
    AccountStatus accountStatus(String accountId);

    /** Moves money from the platform to a connected account (releasing held earnings); returns the transfer id. */
    String transfer(TransferCommand command);

    /** Takes back (part of) a transfer made with {@link #transfer} when its sale is refunded. */
    void reverseTransfer(String transferId, long amountPaise, String idempotencyKey);

    record CheckoutRequest(String paymentRef, String idempotencyKey, String title, long amountPaise, String currency, String customerEmail,
                           String destinationAccountId, long applicationFeePaise, String successUrl, String cancelUrl) {
    }

    record CheckoutSession(String sessionId, String url, String paymentIntentId) {
    }

    record RefundCommand(String paymentIntentId, long amountPaise, String idempotencyKey, boolean destinationCharge) {
    }

    record RefundResult(String refundId) {
    }

    record AccountStatus(boolean chargesEnabled, boolean payoutsEnabled, boolean detailsSubmitted) {
    }

    record TransferCommand(String destinationAccountId, long amountPaise, String currency, String idempotencyKey, String paymentRef) {
    }

    /** A verified webhook event: its id, type and the "data.object" JSON (only the fields the handlers read are used). */
    record GatewayEvent(String id, String type, JsonNode object) {
    }

    class GatewayException extends RuntimeException {
        public GatewayException(String message) {
            super(message);
        }
    }

    class InvalidSignatureException extends RuntimeException {
        public InvalidSignatureException(String message) {
            super(message);
        }
    }
}
