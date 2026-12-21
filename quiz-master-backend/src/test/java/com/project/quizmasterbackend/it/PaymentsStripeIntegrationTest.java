package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.payments.GatewayType;
import com.project.quizmasterbackend.payments.PaymentGateway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;


/**
 * Phase 11 with a STRIPE-type gateway that is a test double (no network, no Stripe library): the signed webhook (valid, invalid, repeated,
 * out of order), destination charges with the commission as the application fee, the publish guard until the payout account is ready,
 * held earnings released when it becomes ready, and refunds that go through the gateway (and fail safely).
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username=",
        "app.payments.stripe.secret-key=",
        "app.payments.stripe.webhook-secret=",
        "app.env=development"
})
@AutoConfigureMockMvc
@Import(PaymentsStripeIntegrationTest.FakeStripe.class)
class PaymentsStripeIntegrationTest extends PaymentsTestBase {

    static final String SIG = "test-signature";

    /** A STRIPE-type gateway that records what it was asked and accepts one fixed signature. */
    static class FakeGateway implements PaymentGateway {
        final ObjectMapper mapper = new ObjectMapper();
        final List<CheckoutRequest> checkouts = new CopyOnWriteArrayList<>();
        final List<RefundCommand> refunds = new CopyOnWriteArrayList<>();
        final List<TransferCommand> transfers = new CopyOnWriteArrayList<>();
        final List<String> reversals = new CopyOnWriteArrayList<>();
        final Map<String, Boolean> chargesEnabled = new ConcurrentHashMap<>();
        final AtomicInteger counter = new AtomicInteger();
        volatile boolean failRefunds;

        @Override public GatewayType type() { return GatewayType.STRIPE; }

        @Override public CheckoutSession createCheckout(CheckoutRequest r) {
            checkouts.add(r);
            return new CheckoutSession("cs_fake_" + r.paymentRef(), "https://checkout.example/" + r.paymentRef(), "pi_fake_" + r.paymentRef());
        }

        @Override public GatewayEvent verifyWebhook(byte[] rawBody, String header) {
            if (!SIG.equals(header)) throw new InvalidSignatureException("bad signature");
            try {
                JsonNode n = mapper.readTree(rawBody);
                return new GatewayEvent(n.path("id").asText(), n.path("type").asText(), n.path("data").path("object"));
            } catch (IOException e) {
                throw new InvalidSignatureException("not json");
            }
        }

        @Override public RefundResult refund(RefundCommand c) {
            if (failRefunds) throw new GatewayException("simulated outage");
            refunds.add(c);
            return new RefundResult("re_fake_" + java.util.UUID.randomUUID());
        }

        @Override public String createConnectedAccount(String email, long sellerUserId) { return "acct_fake_" + sellerUserId; }
        @Override public String onboardingLink(String accountId, String returnUrl, String refreshUrl) { return "https://connect.example/onboard/" + accountId; }

        @Override public AccountStatus accountStatus(String accountId) {
            boolean ready = chargesEnabled.getOrDefault(accountId, false);
            return new AccountStatus(ready, ready, ready);
        }

        @Override public String transfer(TransferCommand c) {
            transfers.add(c);
            return "tr_fake_" + java.util.UUID.randomUUID();
        }

        @Override public void reverseTransfer(String transferId, long amountPaise, String idempotencyKey) { reversals.add(transferId + ":" + amountPaise); }
    }

    @TestConfiguration
    static class FakeStripe {
        @Bean
        @Primary
        FakeGateway fakeGateway() {
            return new FakeGateway();
        }
    }

    @Autowired FakeGateway gateway;
    @Autowired MockMvc webhookMvc;

    // ---------------------------------------------------------------- helpers

    /** Sends a webhook the way Stripe does: raw JSON body and a signature header. */
    int webhook(String eventId, String type, Map<String, Object> object, String signature) throws Exception {
        String body = json.writeValueAsString(Map.of("id", eventId, "type", type, "data", Map.of("object", object)));
        var b = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/payments/stripe/webhook").contentType(MediaType.APPLICATION_JSON).content(body.getBytes(StandardCharsets.UTF_8));
        if (signature != null) b.header("Stripe-Signature", signature);
        return webhookMvc.perform(b).andReturn().getResponse().getStatus();
    }

    int webhook(String eventId, String type, Map<String, Object> object) throws Exception {
        return webhook(eventId, type, object, SIG);
    }

    String evt() {
        return "evt_" + uniq("e");
    }

    Map<String, Object> sessionPaid(String ref, long amount) {
        return Map.of("id", "cs_fake_" + ref, "client_reference_id", ref, "payment_status", "paid", "amount_total", amount, "currency", "inr", "payment_intent", "pi_fake_" + ref);
    }

    /** Makes the creator's payout account ready (as Stripe's account.updated does). */
    void makeReady(Creator c) throws Exception {
        String account = "acct_fake_" + c.userId();
        gateway.chargesEnabled.put(account, true);
        assertThat(webhook(evt(), "account.updated", Map.of("id", account, "charges_enabled", true, "payouts_enabled", true, "details_submitted", true))).isEqualTo(200);
    }

    void makeNotReady(Creator c) throws Exception {
        String account = "acct_fake_" + c.userId();
        gateway.chargesEnabled.put(account, false);
        assertThat(webhook(evt(), "account.updated", Map.of("id", account, "charges_enabled", false, "payouts_enabled", false, "details_submitted", true))).isEqualTo(200);
    }

    Creator readyCreator() throws Exception {
        Creator c = newCreator();
        post(c.token(), "/api/creator/payout-account/onboarding-link", null, 200);
        makeReady(c);
        return c;
    }

    String checkout(Person buyer, long quiz) throws Exception {
        return post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", null, 200).get("paymentRef").asText();
    }

    String status(String ref) {
        return jdbc.queryForObject("select status from payment where public_ref = ?", String.class, ref);
    }

    // ---------------------------------------------------------------- tests

    @Test
    void aPaidQuizNeedsAReadyPayoutAccountBeforeItIsPublished() throws Exception {
        assertThat(get(null, "/api/public/payments/config", 200).get("gateway").asText()).isEqualTo("STRIPE");
        Creator c = newCreator();
        long paid = draftPaid(c.token(), "Guarded " + uniq("g"), 4900);
        long free = draftPaid(c.token(), "Free " + uniq("f"), 0);

        assertThat(code(post(c.token(), "/api/org/quizzes/" + paid + "/publish", null, 409))).isEqualTo("PAYOUT_ACCOUNT_REQUIRED");
        post(c.token(), "/api/org/quizzes/" + free + "/publish", null, 200); // free quizzes are never blocked

        assertThat(get(c.token(), "/api/creator/payout-account", 200).get("status").asText()).isEqualTo("NOT_STARTED");
        JsonNode link = post(c.token(), "/api/creator/payout-account/onboarding-link", null, 200);
        assertThat(link.get("demo").asBoolean()).isFalse();
        assertThat(link.get("url").asText()).startsWith("https://connect.example/onboard/acct_fake_" + c.userId());
        assertThat(get(c.token(), "/api/creator/payout-account", 200).get("status").asText()).isEqualTo("PENDING");
        assertThat(code(post(c.token(), "/api/org/quizzes/" + paid + "/publish", null, 409))).as("started is not ready").isEqualTo("PAYOUT_ACCOUNT_REQUIRED");

        // an unsigned account.updated changes nothing; the signed one does
        assertThat(webhook(evt(), "account.updated", Map.of("id", "acct_fake_" + c.userId(), "charges_enabled", true), "forged")).isEqualTo(400);
        assertThat(code(post(c.token(), "/api/org/quizzes/" + paid + "/publish", null, 409))).isEqualTo("PAYOUT_ACCOUNT_REQUIRED");
        makeReady(c);
        assertThat(get(c.token(), "/api/creator/payout-account", 200).get("status").asText()).isEqualTo("READY");
        post(c.token(), "/api/org/quizzes/" + paid + "/publish", null, 200);
        assertThat(mails("payout-account-ready", jdbc.queryForObject("select email from users where user_id = ?", String.class, c.userId()))).isEqualTo(1);
    }

    @Test
    void theWebhookIsVerifiedDeduplicatedAndSurvivesEventsInAnyOrder() throws Exception {
        Creator c = readyCreator();
        long quiz = publishedPaid(c.token(), "Hook " + uniq("h"), 4900);
        Person buyer = registerUser();
        String questions = "/api/question/?quizId=" + quiz;

        JsonNode checkout = post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", null, 200);
        String ref = checkout.get("paymentRef").asText();
        assertThat(checkout.get("gateway").asText()).isEqualTo("STRIPE");
        assertThat(checkout.get("checkoutUrl").asText()).isEqualTo("https://checkout.example/" + ref);
        post(buyer.token(), "/api/payments/demo/" + ref + "/complete", null, 404); // no demo shortcut with real payments
        // destination charge: the creator's account is paid, the platform keeps the commission as the application fee
        PaymentGateway.CheckoutRequest sent = gateway.checkouts.stream().filter(r -> r.paymentRef().equals(ref)).findFirst().orElseThrow();
        assertThat(sent.amountPaise()).isEqualTo(4900);
        assertThat(sent.applicationFeePaise()).isEqualTo(980);
        assertThat(sent.destinationAccountId()).isEqualTo("acct_fake_" + c.userId());
        assertThat(post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", null, 200).get("paymentRef").asText()).as("same open checkout").isEqualTo(ref);
        assertThat(gateway.checkouts.stream().filter(r -> r.paymentRef().equals(ref)).count()).isEqualTo(1);

        // signature: missing, wrong, and not json are refused and change nothing
        assertThat(webhook(evt(), "checkout.session.completed", sessionPaid(ref, 4900), null)).isEqualTo(400);
        assertThat(webhook(evt(), "checkout.session.completed", sessionPaid(ref, 4900), "wrong")).isEqualTo(400);
        assertThat(status(ref)).isEqualTo("PENDING");
        assertThat(code(get(buyer.token(), questions, 409))).isEqualTo("PAYMENT_REQUIRED");

        // a refund event that arrives before the payment event is answered 503 so Stripe sends it again
        String early = evt();
        Map<String, Object> charge = Map.of("payment_intent", "pi_fake_" + ref, "amount_refunded", 1000);
        assertThat(webhook(early, "charge.refunded", charge)).isEqualTo(503);
        assertThat(count("select count(*) from payment_event where gateway_event_id = ?", early)).as("a failed event is not recorded").isZero();

        // the amount must match the price: a session for another amount never opens the quiz
        assertThat(webhook(evt(), "checkout.session.completed", sessionPaid(ref, 100))).isEqualTo(200);
        assertThat(status(ref)).isEqualTo("PENDING");
        assertThat(count("select count(*) from audit_log where action = 'PAYMENT_REJECTED_MISMATCH' and details like ?", "%" + ref + "%")).isEqualTo(1);

        // the real event: paid once, and a delivery of the same event again changes nothing
        String paidEvent = evt();
        assertThat(webhook(paidEvent, "checkout.session.completed", sessionPaid(ref, 4900))).isEqualTo(200);
        assertThat(status(ref)).isEqualTo("PAID");
        assertThat(webhook(paidEvent, "checkout.session.completed", sessionPaid(ref, 4900))).isEqualTo(200);
        assertThat(count("select count(*) from payment_event where gateway_event_id = ?", paidEvent)).isEqualTo(1);
        assertThat(mails("payment-succeeded", emailOf(buyer))).isEqualTo(1);
        assertThat(count("select count(*) from audit_log where action = 'PAYMENT_PAID' and details like ?", "%" + ref + "%")).isEqualTo(1);
        // only a hash of the event is stored, never the body
        assertThat(jdbc.queryForObject("select payload_hash from payment_event where gateway_event_id = ?", String.class, paidEvent)).matches("[0-9a-f]{64}");
        assertThat(get(buyer.token(), questions, 200)).hasSize(1);

        // late "expired" / "failed" events never take back a received payment
        assertThat(webhook(evt(), "checkout.session.expired", Map.of("id", "cs_fake_" + ref, "client_reference_id", ref))).isEqualTo(200);
        assertThat(webhook(evt(), "payment_intent.payment_failed", Map.of("metadata", Map.of("paymentRef", ref), "last_payment_error", Map.of("message", "x")))).isEqualTo(200);
        assertThat(status(ref)).isEqualTo("PAID");
        assertThat(get(buyer.token(), questions, 200)).hasSize(1);

        // the destination charge's transfer event settles the creator's earning exactly once
        assertThat(jdbc.queryForObject("select ce.status from creator_earning ce join payment p on p.id = ce.payment_id where p.public_ref = ?", String.class, ref)).isEqualTo("PENDING");
        Map<String, Object> transfer = Map.of("id", "tr_" + ref, "amount", 3920, "transfer_group", "group_pi_fake_" + ref);
        assertThat(webhook(evt(), "transfer.created", transfer)).isEqualTo(200);
        assertThat(webhook(evt(), "transfer.created", transfer)).isEqualTo(200);
        assertThat(jdbc.queryForObject("select ce.status from creator_earning ce join payment p on p.id = ce.payment_id where p.public_ref = ?", String.class, ref)).isEqualTo("PAID_OUT");
        assertThat(count("select count(*) from settlement where reference = ?", "tr_" + ref)).isEqualTo(1);
        assertThat(get(c.token(), "/api/creator/earnings/summary", 200).at("/real/paidOutPaise").asLong()).isGreaterThanOrEqualTo(3920);

        // unknown event types and unknown payments are accepted and ignored (Stripe must not keep retrying them)
        assertThat(webhook(evt(), "customer.created", Map.of("id", "cus_1"))).isEqualTo(200);
        assertThat(webhook(evt(), "checkout.session.completed", sessionPaid("QP-ZZZZ-ZZZZ", 4900))).isEqualTo(200);
    }

    @Test
    void aFailedPaymentCanStillBeRepairedByALateSuccessAndAFailureIsNotPaid() throws Exception {
        Creator c = readyCreator();
        long quiz = publishedPaid(c.token(), "Fail " + uniq("f"), 2500);
        Person buyer = registerUser();
        String ref = checkout(buyer, quiz);

        assertThat(webhook(evt(), "payment_intent.payment_failed", Map.of("metadata", Map.of("paymentRef", ref), "last_payment_error", Map.of("message", "Card declined")))).isEqualTo(200);
        assertThat(status(ref)).isEqualTo("FAILED");
        assertThat(code(get(buyer.token(), "/api/question/?quizId=" + quiz, 409))).isEqualTo("PAYMENT_REQUIRED");
        assertThat(mails("payment-failed", emailOf(buyer))).isEqualTo(1);
        assertThat(get(buyer.token(), "/api/payments/" + ref, 200).get("failureReason").asText()).isEqualTo("Card declined");

        // the success event of the same checkout arrives late: it wins
        assertThat(webhook(evt(), "checkout.session.completed", sessionPaid(ref, 2500))).isEqualTo(200);
        assertThat(status(ref)).isEqualTo("PAID");
        assertThat(get(buyer.token(), "/api/question/?quizId=" + quiz, 200)).hasSize(1);

        // an expired checkout is cancelled, and a new checkout can then be started
        Person second = registerUser();
        String ref2 = checkout(second, quiz);
        assertThat(webhook(evt(), "checkout.session.expired", Map.of("id", "cs_fake_" + ref2, "client_reference_id", ref2))).isEqualTo(200);
        assertThat(status(ref2)).isEqualTo("CANCELLED");
        assertThat(checkout(second, quiz)).isNotEqualTo(ref2);
    }

    @Test
    void earningsOfASaleMadeBeforeOnboardingAreHeldThenReleasedByATransfer() throws Exception {
        Creator c = readyCreator();
        long quiz = publishedPaid(c.token(), "Held " + uniq("h"), 10000);
        makeNotReady(c); // the account was restricted after publishing
        Person buyer = registerUser();
        String ref = checkout(buyer, quiz);
        PaymentGateway.CheckoutRequest sent = gateway.checkouts.stream().filter(r -> r.paymentRef().equals(ref)).findFirst().orElseThrow();
        assertThat(sent.destinationAccountId()).as("no destination while the account is not ready").isNull();
        assertThat(webhook(evt(), "checkout.session.completed", sessionPaid(ref, 10000))).isEqualTo(200);

        JsonNode summary = get(c.token(), "/api/creator/earnings/summary", 200);
        assertThat(summary.at("/real/heldPaise").asLong()).isEqualTo(8000);
        assertThat(summary.at("/demo/sales").asLong()).isZero();
        int transfersBefore = gateway.transfers.size();

        makeReady(c);
        assertThat(gateway.transfers).hasSize(transfersBefore + 1);
        PaymentGateway.TransferCommand t = gateway.transfers.get(gateway.transfers.size() - 1);
        assertThat(t.amountPaise()).isEqualTo(8000);
        assertThat(t.destinationAccountId()).isEqualTo("acct_fake_" + c.userId());
        assertThat(get(c.token(), "/api/creator/earnings/summary", 200).at("/real/heldPaise").asLong()).isZero();
        assertThat(count("select count(*) from audit_log where action = 'EARNINGS_RELEASED' and target_id = ?", c.userId())).isEqualTo(1);
        // becoming ready again does not pay twice
        makeReady(c);
        assertThat(gateway.transfers).hasSize(transfersBefore + 1);
    }

    @Test
    void refundsGoThroughTheGatewayAndAFailureLeavesThePaymentUntouched() throws Exception {
        Creator c = readyCreator();
        long quiz = publishedPaid(c.token(), "Refund " + uniq("r"), 6000);
        Person buyer = registerUser();
        String ref = checkout(buyer, quiz);
        assertThat(webhook(evt(), "checkout.session.completed", sessionPaid(ref, 6000))).isEqualTo(200);
        long id = post(buyer.token(), "/api/payments/" + ref + "/refund-requests", Map.of("reason", "Wrong quiz"), 200).get("id").asLong();

        gateway.failRefunds = true;
        try {
            assertThat(code(post(adminToken, "/api/admin/refunds/" + id + "/approve", Map.of(), 502))).isEqualTo("REFUND_GATEWAY_ERROR");
        } finally {
            gateway.failRefunds = false;
        }
        assertThat(status(ref)).isEqualTo("PAID");
        assertThat(money("select refunded_paise from payment where public_ref = ?", ref)).isZero();
        assertThat(jdbc.queryForObject("select status from refund where id = ?", String.class, id)).isEqualTo("FAILED");

        // a new request after the failure goes through: partial first, with the destination charge flag
        long second = post(buyer.token(), "/api/payments/" + ref + "/refund-requests", Map.of("reason", "Please retry"), 200).get("id").asLong();
        JsonNode partial = post(adminToken, "/api/admin/refunds/" + second + "/approve", Map.of("amountPaise", 1500, "note", "Partial"), 200);
        assertThat(partial.get("status").asText()).isEqualTo("PROCESSED");
        PaymentGateway.RefundCommand sent = gateway.refunds.get(gateway.refunds.size() - 1);
        assertThat(sent.amountPaise()).isEqualTo(1500);
        assertThat(sent.paymentIntentId()).isEqualTo("pi_fake_" + ref);
        assertThat(sent.destinationCharge()).isTrue();
        assertThat(status(ref)).isEqualTo("PARTIALLY_REFUNDED");

        // the rest, then Stripe's own charge.refunded event for the same total changes nothing
        post(adminToken, "/api/admin/payments/" + ref + "/refund", Map.of("note", "Rest"), 200);
        assertThat(status(ref)).isEqualTo("REFUNDED");
        assertThat(webhook(evt(), "charge.refunded", Map.of("payment_intent", "pi_fake_" + ref, "amount_refunded", 6000))).isEqualTo(200);
        assertThat(money("select refunded_paise from payment where public_ref = ?", ref)).isEqualTo(6000);
        assertThat(count("select count(*) from refund r join payment p on p.id = r.payment_id where p.public_ref = ? and r.status = 'PROCESSED'", ref)).isEqualTo(2);
        assertThat(code(get(buyer.token(), "/api/question/?quizId=" + quiz, 409))).isEqualTo("PAYMENT_REQUIRED");
    }

    @Test
    void aRefundMadeInTheStripeDashboardIsRecordedAndTakesAccessAway() throws Exception {
        Creator c = readyCreator();
        long quiz = publishedPaid(c.token(), "Dash " + uniq("d"), 4000);
        Person buyer = registerUser();
        String ref = checkout(buyer, quiz);
        assertThat(webhook(evt(), "checkout.session.completed", sessionPaid(ref, 4000))).isEqualTo(200);

        assertThat(webhook(evt(), "charge.refunded", Map.of("payment_intent", "pi_fake_" + ref, "amount_refunded", 4000))).isEqualTo(200);
        assertThat(status(ref)).isEqualTo("REFUNDED");
        assertThat(jdbc.queryForObject("select r.origin from refund r join payment p on p.id = r.payment_id where p.public_ref = ?", String.class, ref)).isEqualTo("GATEWAY");
        assertThat(code(get(buyer.token(), "/api/question/?quizId=" + quiz, 409))).isEqualTo("PAYMENT_REQUIRED");
        assertThat(mails("refund-processed", emailOf(buyer))).isEqualTo(1);
    }
}
