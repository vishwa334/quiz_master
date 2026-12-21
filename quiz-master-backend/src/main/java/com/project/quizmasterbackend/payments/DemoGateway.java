package com.project.quizmasterbackend.payments;

import java.util.UUID;

/**
 * The DEMO gateway: no network, no money. A checkout has no hosted page (the buyer confirms in the app), refunds and transfers are
 * pretend, and connected accounts are ready at once. Only available when Stripe is not configured and the app is not in production.
 */
public class DemoGateway implements PaymentGateway {

    @Override
    public GatewayType type() {
        return GatewayType.DEMO;
    }

    @Override
    public CheckoutSession createCheckout(CheckoutRequest request) {
        return new CheckoutSession("demo_cs_" + request.paymentRef(), null, "demo_pi_" + request.paymentRef());
    }

    @Override
    public GatewayEvent verifyWebhook(byte[] rawBody, String signatureHeader) {
        throw new InvalidSignatureException("Webhooks are not available in DEMO mode");
    }

    @Override
    public RefundResult refund(RefundCommand command) {
        return new RefundResult("demo_re_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
    }

    @Override
    public String createConnectedAccount(String email, long sellerUserId) {
        return "acct_demo_" + sellerUserId;
    }

    @Override
    public String onboardingLink(String accountId, String returnUrl, String refreshUrl) {
        return returnUrl;
    }

    @Override
    public AccountStatus accountStatus(String accountId) {
        return new AccountStatus(true, true, true);
    }

    @Override
    public String transfer(TransferCommand command) {
        return "demo_tr_" + command.paymentRef();
    }

    @Override
    public void reverseTransfer(String transferId, long amountPaise, String idempotencyKey) {
    }
}
