package com.project.quizmasterbackend.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Account;
import com.stripe.model.AccountLink;
import com.stripe.model.Refund;
import com.stripe.model.Transfer;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.AccountCreateParams;
import com.stripe.param.AccountLinkCreateParams;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.TransferCreateParams;
import com.stripe.param.TransferReversalCollectionCreateParams;
import com.stripe.param.checkout.SessionCreateParams;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The only class that talks to Stripe (official stripe-java, API key passed per request, never stored in a global). Destination charges:
 * the buyer pays the platform, {@code application_fee_amount} is the commission and {@code transfer_data.destination} is the creator's
 * Express account. Webhook bodies are verified with the raw bytes and STRIPE_WEBHOOK_SECRET, then read with Jackson (so a newer Stripe API
 * version cannot break parsing). Errors become {@link GatewayException} with a scrubbed message: keys and payloads are never logged.
 */
public class StripeGateway implements PaymentGateway {

    /** Seconds a webhook timestamp may differ from now (Stripe's default). */
    static final long TOLERANCE_SECONDS = 300;

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String secretKey;
    private final String webhookSecret;
    private final String connectCountry;

    public StripeGateway(String secretKey, String webhookSecret, String connectCountry) {
        this.secretKey = secretKey.trim();
        this.webhookSecret = webhookSecret.trim();
        this.connectCountry = connectCountry == null || connectCountry.isBlank() ? "IN" : connectCountry.trim().toUpperCase(Locale.ROOT);
    }

    @Override
    public GatewayType type() {
        return GatewayType.STRIPE;
    }

    private RequestOptions options(String idempotencyKey) {
        RequestOptions.RequestOptionsBuilder b = RequestOptions.builder().setApiKey(secretKey);
        if (idempotencyKey != null) b.setIdempotencyKey(idempotencyKey);
        return b.build();
    }

    @Override
    public CheckoutSession createCheckout(CheckoutRequest r) {
        SessionCreateParams.PaymentIntentData.Builder intent = SessionCreateParams.PaymentIntentData.builder()
                .putMetadata("paymentRef", r.paymentRef());
        if (r.destinationAccountId() != null) {
            if (r.applicationFeePaise() > 0) intent.setApplicationFeeAmount(r.applicationFeePaise());
            intent.setTransferData(SessionCreateParams.PaymentIntentData.TransferData.builder().setDestination(r.destinationAccountId()).build());
        }
        SessionCreateParams.Builder params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                .setSuccessUrl(r.successUrl())
                .setCancelUrl(r.cancelUrl())
                .setClientReferenceId(r.paymentRef())
                .putMetadata("paymentRef", r.paymentRef())
                .setPaymentIntentData(intent.build())
                .addLineItem(SessionCreateParams.LineItem.builder().setQuantity(1L)
                        .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency(r.currency().toLowerCase(Locale.ROOT))
                                .setUnitAmount(r.amountPaise())
                                .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder().setName(trim(r.title(), 200)).build())
                                .build())
                        .build());
        if (r.customerEmail() != null && !r.customerEmail().isBlank()) params.setCustomerEmail(r.customerEmail());
        try {
            Session s = Session.create(params.build(), options(r.idempotencyKey()));
            return new CheckoutSession(s.getId(), s.getUrl(), s.getPaymentIntent());
        } catch (StripeException e) {
            throw wrap("Could not start the Stripe checkout", e);
        }
    }

    @Override
    public void expireCheckout(String sessionId) {
        if (sessionId == null || sessionId.startsWith("demo_")) return;
        try {
            Session.retrieve(sessionId, options(null)).expire(options(null));
        } catch (StripeException e) {
            // Already expired or completed: nothing to do.
        }
    }

    @Override
    public GatewayEvent verifyWebhook(byte[] rawBody, String signatureHeader) {
        if (rawBody == null || signatureHeader == null || signatureHeader.isBlank()) throw new InvalidSignatureException("Missing signature");
        String payload = new String(rawBody, StandardCharsets.UTF_8);
        try {
            Webhook.Signature.verifyHeader(payload, signatureHeader, webhookSecret, TOLERANCE_SECONDS);
        } catch (SignatureVerificationException e) {
            throw new InvalidSignatureException("Signature does not match");
        }
        try {
            JsonNode root = JSON.readTree(payload);
            String id = root.path("id").asText("");
            String type = root.path("type").asText("");
            if (id.isBlank() || type.isBlank()) throw new InvalidSignatureException("Not a Stripe event");
            return new GatewayEvent(id, type, root.path("data").path("object"));
        } catch (IOException e) {
            throw new InvalidSignatureException("Body is not JSON");
        }
    }

    @Override
    public RefundResult refund(RefundCommand c) {
        RefundCreateParams.Builder p = RefundCreateParams.builder().setPaymentIntent(c.paymentIntentId()).setAmount(c.amountPaise());
        if (c.destinationCharge()) {
            p.setReverseTransfer(true);
            p.setRefundApplicationFee(true);
        }
        try {
            return new RefundResult(Refund.create(p.build(), options(c.idempotencyKey())).getId());
        } catch (StripeException e) {
            throw wrap("Stripe could not refund this payment", e);
        }
    }

    @Override
    public String createConnectedAccount(String email, long sellerUserId) {
        AccountCreateParams.Builder p = AccountCreateParams.builder()
                .setType(AccountCreateParams.Type.EXPRESS)
                .setCountry(connectCountry)
                .setCapabilities(AccountCreateParams.Capabilities.builder()
                        .setCardPayments(AccountCreateParams.Capabilities.CardPayments.builder().setRequested(true).build())
                        .setTransfers(AccountCreateParams.Capabilities.Transfers.builder().setRequested(true).build())
                        .build())
                .putMetadata("sellerUserId", Long.toString(sellerUserId));
        if (email != null && !email.isBlank()) p.setEmail(email);
        try {
            return Account.create(p.build(), options("acct-seller-" + sellerUserId)).getId();
        } catch (StripeException e) {
            throw wrap("Could not create the payout account", e);
        }
    }

    @Override
    public String onboardingLink(String accountId, String returnUrl, String refreshUrl) {
        try {
            return AccountLink.create(AccountLinkCreateParams.builder().setAccount(accountId).setReturnUrl(returnUrl).setRefreshUrl(refreshUrl)
                    .setType(AccountLinkCreateParams.Type.ACCOUNT_ONBOARDING).build(), options(null)).getUrl();
        } catch (StripeException e) {
            throw wrap("Could not create the onboarding link", e);
        }
    }

    @Override
    public AccountStatus accountStatus(String accountId) {
        try {
            Account a = Account.retrieve(accountId, options(null));
            return new AccountStatus(Boolean.TRUE.equals(a.getChargesEnabled()), Boolean.TRUE.equals(a.getPayoutsEnabled()),
                    Boolean.TRUE.equals(a.getDetailsSubmitted()));
        } catch (StripeException e) {
            throw wrap("Could not read the payout account", e);
        }
    }

    @Override
    public String transfer(TransferCommand c) {
        try {
            return Transfer.create(TransferCreateParams.builder().setAmount(c.amountPaise()).setCurrency(c.currency().toLowerCase(Locale.ROOT))
                    .setDestination(c.destinationAccountId()).setTransferGroup(c.paymentRef()).putMetadata("paymentRef", c.paymentRef()).build(),
                    options(c.idempotencyKey())).getId();
        } catch (StripeException e) {
            throw wrap("Could not transfer the earning", e);
        }
    }

    @Override
    public void reverseTransfer(String transferId, long amountPaise, String idempotencyKey) {
        try {
            Transfer.retrieve(transferId, options(null)).getReversals()
                    .create(TransferReversalCollectionCreateParams.builder().setAmount(amountPaise).build(), options(idempotencyKey));
        } catch (StripeException e) {
            throw wrap("Could not reverse the transfer", e);
        }
    }

    /** A message that is safe to store and show: Stripe's code and text with anything that looks like a key removed. */
    static GatewayException wrap(String what, StripeException e) {
        String code = e.getCode() == null ? "" : " (" + e.getCode() + ")";
        String detail = e.getMessage() == null ? "" : ": " + scrub(e.getMessage());
        return new GatewayException(trim(what + code + detail, 300));
    }

    static String scrub(String text) {
        return text.replaceAll("(sk|rk|pk|whsec)_[A-Za-z0-9_*]+", "[redacted]");
    }

    private static String trim(String s, int max) {
        return s == null ? "" : s.length() > max ? s.substring(0, max) : s;
    }
}
