package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 11 with the DEMO gateway (no Stripe keys) on the real PostgreSQL schema "it_test": checkout from the database price, the
 * simulated payment, entitlement, receipt, commission frozen on each payment, creator earnings (held until the payout account is ready),
 * refund request and admin decision, and the access rules of every payment API.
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
class PaymentsDemoIntegrationTest extends PaymentsTestBase {

    String ref(JsonNode checkout) {
        return checkout.get("paymentRef").asText();
    }

    @Test
    void theBuyerPaysAtTheDatabasePriceAndTheQuizOpens() throws Exception {
        assertThat(get(null, "/api/public/payments/config", 200).get("gateway").asText()).isEqualTo("DEMO");
        Creator c = newCreator();
        long quiz = publishedPaid(c.token(), "Paid " + uniq("p"), 4900);
        Person buyer = registerUser();
        String questions = "/api/question/?quizId=" + quiz;

        post(null, "/api/quizzes/" + quiz + "/checkout", null, 401);
        assertThat(code(get(buyer.token(), questions, 409))).isEqualTo("PAYMENT_REQUIRED");

        // the price comes from the database: the request carries no amount, and a client body is ignored
        JsonNode checkout = post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", Map.of("amountPaise", 1, "pricePaise", 1), 200);
        assertThat(checkout.get("amountPaise").asLong()).isEqualTo(4900);
        assertThat(checkout.get("completed").asBoolean()).isFalse();
        assertThat(checkout.get("gateway").asText()).isEqualTo("DEMO");
        assertThat(checkout.has("checkoutUrl") && !checkout.get("checkoutUrl").isNull()).isFalse();
        String ref = ref(checkout);
        assertThat(ref).matches("QP-[A-Z0-9]{4}-[A-Z0-9]{4}");
        // asking again reuses the open checkout
        assertThat(ref(post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", null, 200))).isEqualTo(ref);
        assertThat(count("select count(*) from payment where user_id = ? and quiz_id = ?", buyer.id(), quiz)).isEqualTo(1);
        assertThat(code(get(buyer.token(), questions, 409))).as("not paid yet").isEqualTo("PAYMENT_REQUIRED");

        // only the buyer can complete it
        Person other = registerUser();
        post(other.token(), "/api/payments/demo/" + ref + "/complete", null, 404);
        get(other.token(), "/api/payments/" + ref, 404);
        get(null, "/api/payments/" + ref, 401);

        JsonNode paid = post(buyer.token(), "/api/payments/demo/" + ref + "/complete", null, 200);
        assertThat(paid.get("status").asText()).isEqualTo("PAID");
        assertThat(paid.get("receiptAvailable").asBoolean()).isTrue();
        assertThat(paid.get("canRequestRefund").asBoolean()).isTrue();
        assertThat(post(buyer.token(), "/api/payments/demo/" + ref + "/complete", null, 200).get("status").asText()).as("repeat is harmless").isEqualTo("PAID");
        // 20 % commission frozen on the payment: 980 + 3920 = 4900
        assertThat(money("select commission_paise from payment where public_ref = ?", ref)).isEqualTo(980);
        assertThat(money("select seller_amount_paise from payment where public_ref = ?", ref)).isEqualTo(3920);
        assertThat(jdbc.queryForObject("select commission_rate from payment where public_ref = ?", java.math.BigDecimal.class, ref)).isEqualByComparingTo("20.00");

        assertThat(get(buyer.token(), questions, 200)).hasSize(1);
        post(buyer.token(), "/api/quizResult/submit?quizId=" + quiz, Map.of(), 200);
        assertThat(code(get(other.token(), questions, 409))).as("one person's payment never opens it for another").isEqualTo("PAYMENT_REQUIRED");

        // it cannot be bought twice, free quizzes are not sold, and unknown quizzes are 404
        assertThat(code(post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", null, 409))).isEqualTo("ALREADY_ENTITLED");
        long free = publishedPaid(c.token(), "Free " + uniq("f"), 0);
        assertThat(code(post(buyer.token(), "/api/quizzes/" + free + "/checkout", null, 409))).isEqualTo("NOT_PAID_QUIZ");
        post(buyer.token(), "/api/quizzes/999999999/checkout", null, 404);
        long draft = draftPaid(c.token(), "Draft " + uniq("d"), 2500);
        post(buyer.token(), "/api/quizzes/" + draft + "/checkout", null, 404);
        // the creator does not buy their own quiz
        assertThat(code(post(c.token(), "/api/quizzes/" + quiz + "/checkout", null, 409))).isEqualTo("ALREADY_ENTITLED");

        // receipt: a PDF with the reference, for the buyer and the admin only
        MockHttpServletResponse pdf = raw(buyer.token(), "/api/payments/" + ref + "/receipt.pdf");
        assertThat(pdf.getStatus()).isEqualTo(200);
        assertThat(pdf.getContentType()).isEqualTo("application/pdf");
        assertThat(pdfText(pdf.getContentAsByteArray())).contains(ref).contains("DEMO PAYMENT");
        assertThat(raw(other.token(), "/api/payments/" + ref + "/receipt.pdf").getStatus()).isEqualTo(404);
        assertThat(raw(adminToken, "/api/payments/" + ref + "/receipt.pdf").getStatus()).isEqualTo(200);

        // the confirmation email is queued once and carries the receipt as a PDF attachment
        assertThat(mails("payment-succeeded", emailOf(buyer))).isEqualTo(1);
        assertThat(count("select count(*) from email_attachment a join email_outbox o on o.id = a.outbox_id where a.kind = 'PAYMENT_RECEIPT' and o.to_address = ?", emailOf(buyer))).isEqualTo(1);

        // my payments, paged by cursor
        long quiz2 = publishedPaid(c.token(), "Second " + uniq("s"), 1500);
        post(buyer.token(), "/api/payments/demo/" + ref(post(buyer.token(), "/api/quizzes/" + quiz2 + "/checkout", null, 200)) + "/complete", null, 200);
        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            JsonNode page = get(buyer.token(), "/api/me/payments?limit=1" + (cursor == null ? "" : "&cursor=" + cursor), 200);
            assertThat(page.get("items").size()).isLessThanOrEqualTo(1);
            page.get("items").forEach(i -> seen.add(i.get("ref").asText()));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asText();
        } while (cursor != null);
        assertThat(seen).hasSize(2).contains(ref).doesNotHaveDuplicates();
        assertThat(get(other.token(), "/api/me/payments", 200).get("items")).isEmpty();
    }

    @Test
    void creatorEarningsAreHeldUntilThePayoutAccountIsReady() throws Exception {
        Creator c = newCreator();
        long quiz = publishedPaid(c.token(), "Earn " + uniq("e"), 10000);
        Person buyer = registerUser();
        String ref = ref(post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", null, 200));
        post(buyer.token(), "/api/payments/demo/" + ref + "/complete", null, 200);

        JsonNode before = get(c.token(), "/api/creator/earnings/summary", 200);
        assertThat(before.get("gateway").asText()).isEqualTo("DEMO");
        assertThat(before.at("/demo/sales").asLong()).isEqualTo(1);
        assertThat(before.at("/demo/netPaise").asLong()).isEqualTo(8000);
        assertThat(before.at("/demo/commissionPaise").asLong()).isEqualTo(2000);
        assertThat(before.at("/demo/heldPaise").asLong()).as("not onboarded: held").isEqualTo(8000);
        assertThat(before.at("/real/sales").asLong()).isZero();
        assertThat(get(c.token(), "/api/creator/payout-account", 200).get("status").asText()).isEqualTo("NOT_STARTED");

        JsonNode onboarding = post(c.token(), "/api/creator/payout-account/onboarding-link", null, 200);
        assertThat(onboarding.get("demo").asBoolean()).isTrue();
        assertThat(onboarding.at("/account/status").asText()).isEqualTo("READY");
        assertThat(mails("payout-account-ready", c.userId() == 0 ? "" : jdbc.queryForObject("select email from users where user_id = ?", String.class, c.userId()))).isEqualTo(1);

        JsonNode after = get(c.token(), "/api/creator/earnings/summary", 200);
        assertThat(after.at("/demo/heldPaise").asLong()).isZero();
        assertThat(after.at("/demo/paidOutPaise").asLong()).isEqualTo(8000);
        JsonNode list = get(c.token(), "/api/creator/earnings?limit=5", 200);
        assertThat(list.get("items")).hasSize(1);
        assertThat(list.get("items").get(0).get("status").asText()).isEqualTo("PAID_OUT");
        assertThat(list.get("items").get(0).get("paymentRef").asText()).isEqualTo(ref);
        assertThat(count("select count(*) from settlement where seller_user_id = ? and status = 'SIMULATED'", c.userId())).isEqualTo(1);

        // a later sale is paid out at once; nobody else sees these earnings
        Person buyer2 = registerUser();
        String ref2 = ref(post(buyer2.token(), "/api/quizzes/" + quiz + "/checkout", null, 200));
        post(buyer2.token(), "/api/payments/demo/" + ref2 + "/complete", null, 200);
        assertThat(get(c.token(), "/api/creator/earnings/summary", 200).at("/demo/paidOutPaise").asLong()).isEqualTo(16000);
        Creator other = newCreator();
        assertThat(get(other.token(), "/api/creator/earnings", 200).get("items")).isEmpty();
        // creator pages are for creators
        get(buyer.token(), "/api/creator/earnings/summary", 403);
        get(null, "/api/creator/earnings/summary", 401);
    }

    @Test
    void commissionIsFrozenOnEachPaymentAndOnlyAdminsChangeIt() throws Exception {
        Creator c = newCreator();
        long quiz = publishedPaid(c.token(), "Rates " + uniq("r"), 10000);
        Person b1 = registerUser(), b2 = registerUser(), b3 = registerUser();
        String admin = adminToken;

        long original = jdbc.queryForObject("select rate from commission_config where seller_user_id is null", java.math.BigDecimal.class).longValue();
        try {
            assertThat(get(admin, "/api/admin/commission/default", 200).get("ratePercent").asDouble()).isEqualTo((double) original);
            get(c.token(), "/api/admin/commission/default", 403);
            put(c.token(), "/api/admin/commission/default", Map.of("ratePercent", 5), 403);
            put(null, "/api/admin/commission/default", Map.of("ratePercent", 5), 401);

            put(admin, "/api/admin/commission/default", Map.of("ratePercent", 20), 200);
            String r1 = ref(post(b1.token(), "/api/quizzes/" + quiz + "/checkout", null, 200));
            post(b1.token(), "/api/payments/demo/" + r1 + "/complete", null, 200);
            assertThat(money("select commission_paise from payment where public_ref = ?", r1)).isEqualTo(2000);

            // a new default affects later payments only
            put(admin, "/api/admin/commission/default", Map.of("ratePercent", 12.5), 200);
            String r2 = ref(post(b2.token(), "/api/quizzes/" + quiz + "/checkout", null, 200));
            post(b2.token(), "/api/payments/demo/" + r2 + "/complete", null, 200);
            assertThat(money("select commission_paise from payment where public_ref = ?", r2)).isEqualTo(1250);
            assertThat(money("select commission_paise from payment where public_ref = ?", r1)).as("the old payment is untouched").isEqualTo(2000);

            // a creator override beats the default; removing it goes back
            assertThat(put(admin, "/api/admin/commission/creators/" + c.userId(), Map.of("ratePercent", 0), 200).get("overridden").asBoolean()).isTrue();
            assertThat(get(admin, "/api/admin/commission/creators?limit=100", 200).toString()).contains("\"sellerUserId\":" + c.userId());
            String r3 = ref(post(b3.token(), "/api/quizzes/" + quiz + "/checkout", null, 200));
            post(b3.token(), "/api/payments/demo/" + r3 + "/complete", null, 200);
            assertThat(money("select commission_paise from payment where public_ref = ?", r3)).isZero();
            assertThat(money("select seller_amount_paise from payment where public_ref = ?", r3)).isEqualTo(10000);
            delete(admin, "/api/admin/commission/creators/" + c.userId(), 204);
            get(admin, "/api/admin/commission/creators/" + c.userId(), 404);

            // validation
            put(admin, "/api/admin/commission/default", Map.of("ratePercent", 100.5), 400);
            put(admin, "/api/admin/commission/default", Map.of("ratePercent", -1), 400);
            put(admin, "/api/admin/commission/default", Map.of("ratePercent", 10.123), 400);
            put(admin, "/api/admin/commission/default", "{}", 400);
            put(admin, "/api/admin/commission/creators/" + b1.id(), Map.of("ratePercent", 10), 404); // a buyer is not a creator
            assertThat(count("select count(*) from audit_log where action in ('COMMISSION_DEFAULT_CHANGED','COMMISSION_OVERRIDE_SET','COMMISSION_OVERRIDE_REMOVED')")).isGreaterThanOrEqualTo(3);
        } finally {
            put(admin, "/api/admin/commission/default", Map.of("ratePercent", original), 200);
        }
    }

    @Test
    void refundRequestsAdminDecisionsAndTheRulesAroundAttempts() throws Exception {
        Creator c = newCreator();
        long quiz = publishedPaid(c.token(), "Refund " + uniq("r"), 5000);
        Person buyer = registerUser(), other = registerUser();
        String questions = "/api/question/?quizId=" + quiz;
        String ref = ref(post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", null, 200));
        post(other.token(), "/api/payments/demo/" + ref + "/complete", null, 404);
        post(buyer.token(), "/api/payments/demo/" + ref + "/complete", null, 200);
        post(buyer.token(), "/api/creator/payout-account/onboarding-link", null, 403);

        // asking: reason needed, at most 1000 characters, only the buyer, one open request
        post(buyer.token(), "/api/payments/" + ref + "/refund-requests", Map.of("reason", " "), 400);
        assertThat(post(buyer.token(), "/api/payments/" + ref + "/refund-requests", Map.of("reason", "x".repeat(1001)), 400).at("/error/fields/reason").isTextual()).isTrue();
        post(other.token(), "/api/payments/" + ref + "/refund-requests", Map.of("reason", "not mine"), 404);
        JsonNode req = post(buyer.token(), "/api/payments/" + ref + "/refund-requests", Map.of("reason", "x".repeat(1000)), 200);
        assertThat(req.get("status").asText()).isEqualTo("REQUESTED");
        assertThat(req.get("amountPaise").asLong()).isEqualTo(5000);
        assertThat(code(post(buyer.token(), "/api/payments/" + ref + "/refund-requests", Map.of("reason", "again"), 409))).isEqualTo("REFUND_ALREADY_REQUESTED");
        assertThat(get(buyer.token(), "/api/payments/" + ref, 200).get("refundRequested").asBoolean()).isTrue();

        // students cannot use the admin side
        get(buyer.token(), "/api/admin/refunds", 403);
        post(buyer.token(), "/api/admin/refunds/" + req.get("id").asLong() + "/approve", null, 403);
        post(buyer.token(), "/api/admin/payments/" + ref + "/refund", null, 403);
        get(c.token(), "/api/admin/payments", 403);
        get(c.token(), "/api/admin/finance/summary", 403);
        get(null, "/api/admin/refunds", 401);

        // the admin queue shows it with the attempt flag
        long refundId = req.get("id").asLong();
        JsonNode queue = get(adminToken, "/api/admin/refunds?status=REQUESTED&limit=100", 200);
        JsonNode mine = null;
        for (JsonNode i : queue.get("items")) if (i.get("id").asLong() == refundId) mine = i;
        assertThat(mine).isNotNull();
        assertThat(mine.get("paymentRef").asText()).isEqualTo(ref);
        assertThat(mine.get("attemptSubmitted").asBoolean()).isFalse();

        // reject: a note is needed, the buyer is told, the quiz stays open
        post(adminToken, "/api/admin/refunds/" + refundId + "/reject", Map.of("note", ""), 400);
        JsonNode rejected = post(adminToken, "/api/admin/refunds/" + refundId + "/reject", Map.of("note", "Used the quiz"), 200);
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
        assertThat(code(post(adminToken, "/api/admin/refunds/" + refundId + "/reject", Map.of("note", "again"), 409))).isEqualTo("INVALID_TRANSITION");
        assertThat(mails("refund-rejected", emailOf(buyer))).isEqualTo(1);
        assertThat(get(buyer.token(), questions, 200)).hasSize(1);

        // after a submitted attempt a refund needs the override flag and a reason
        post(buyer.token(), "/api/quizResult/submit?quizId=" + quiz, Map.of(), 200);
        JsonNode second = post(buyer.token(), "/api/payments/" + ref + "/refund-requests", Map.of("reason", "Changed my mind"), 200);
        long secondId = second.get("id").asLong();
        JsonNode queue2 = get(adminToken, "/api/admin/refunds?status=REQUESTED&limit=100", 200);
        boolean flagged = false;
        for (JsonNode i : queue2.get("items")) if (i.get("id").asLong() == secondId) flagged = i.get("attemptSubmitted").asBoolean();
        assertThat(flagged).isTrue();
        assertThat(code(post(adminToken, "/api/admin/refunds/" + secondId + "/approve", Map.of(), 409))).isEqualTo("ATTEMPT_ALREADY_SUBMITTED");
        post(adminToken, "/api/admin/refunds/" + secondId + "/approve", Map.of("overrideAfterAttempt", true), 400); // override needs a note
        assertThat(get(buyer.token(), "/api/payments/" + ref, 200).get("status").asText()).isEqualTo("PAID");
        // a partial amount larger than the payment is refused
        post(adminToken, "/api/admin/refunds/" + secondId + "/approve", Map.of("overrideAfterAttempt", true, "note", "ok", "amountPaise", 5001), 400);

        // a partial refund keeps the quiz open and the payment entitling
        JsonNode partial = post(adminToken, "/api/admin/refunds/" + secondId + "/approve", Map.of("overrideAfterAttempt", true, "note", "Goodwill", "amountPaise", 2000), 200);
        assertThat(partial.get("status").asText()).isEqualTo("PROCESSED");
        JsonNode after = get(buyer.token(), "/api/payments/" + ref, 200);
        assertThat(after.get("status").asText()).isEqualTo("PARTIALLY_REFUNDED");
        assertThat(after.get("refundedPaise").asLong()).isEqualTo(2000);
        assertThat(get(buyer.token(), questions, 200)).hasSize(1);
        assertThat(money("select ce.refunded_paise from creator_earning ce join payment p on p.id = ce.payment_id where p.public_ref = ?", ref))
                .as("the creator gives back their share of the refund (80 % of 2000)").isEqualTo(1600);

        // the admin refunds the rest directly: the payment is REFUNDED and the quiz closes again
        post(adminToken, "/api/admin/payments/" + ref + "/refund", Map.of("amountPaise", 3001, "note", "x", "overrideAfterAttempt", true), 400);
        JsonNode rest = post(adminToken, "/api/admin/payments/" + ref + "/refund", Map.of("note", "Course withdrawn", "overrideAfterAttempt", true), 200);
        assertThat(rest.get("amountPaise").asLong()).isEqualTo(3000);
        assertThat(get(buyer.token(), "/api/payments/" + ref, 200).get("status").asText()).isEqualTo("REFUNDED");
        assertThat(code(get(buyer.token(), questions, 409))).isEqualTo("PAYMENT_REQUIRED");
        assertThat(code(post(adminToken, "/api/admin/payments/" + ref + "/refund", Map.of("note", "again", "overrideAfterAttempt", true), 409))).isEqualTo("NOT_REFUNDABLE");
        assertThat(mails("refund-processed", emailOf(buyer))).isEqualTo(2);
        assertThat(money("select ce.refunded_paise from creator_earning ce join payment p on p.id = ce.payment_id where p.public_ref = ?", ref)).isEqualTo(4000);
        assertThat(jdbc.queryForObject("select ce.status from creator_earning ce join payment p on p.id = ce.payment_id where p.public_ref = ?", String.class, ref)).isNotEqualTo("PAID_OUT").isNotEqualTo("HELD");

        // a refunded person can buy again
        String again = ref(post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", null, 200));
        assertThat(again).isNotEqualTo(ref);
        assertThat(count("select count(*) from audit_log where action in ('REFUND_REQUESTED','REFUND_REJECTED','REFUND_PROCESSED') and details like ?", "%" + ref + "%")).isGreaterThanOrEqualTo(3);
    }

    @Test
    void adminListsFiltersExportsAndTheFinanceSummaryKeepsDemoApart() throws Exception {
        Creator c = newCreator();
        long quiz = publishedPaid(c.token(), "Money " + uniq("m"), 3000);
        Person buyer = registerUser();
        JsonNode before = get(adminToken, "/api/admin/finance/summary", 200);
        String ref = ref(post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", null, 200));
        post(buyer.token(), "/api/payments/demo/" + ref + "/complete", null, 200);
        JsonNode afterSale = get(adminToken, "/api/admin/finance/summary", 200);

        assertThat(afterSale.at("/demo/grossPaise").asLong() - before.at("/demo/grossPaise").asLong()).isEqualTo(3000);
        assertThat(afterSale.at("/demo/commissionPaise").asLong() - before.at("/demo/commissionPaise").asLong()).isEqualTo(600);
        assertThat(afterSale.at("/real/grossPaise").asLong()).as("DEMO money is never added to real money").isEqualTo(before.at("/real/grossPaise").asLong());
        assertThat(afterSale.at("/real/payments").asLong()).isEqualTo(before.at("/real/payments").asLong());
        assertThat(afterSale.get("from").asText()).matches("\\d{4}-\\d{2}-\\d{2}");
        get(adminToken, "/api/admin/finance/summary?from=2026-12-19&to=2026-12-01", 400);
        get(adminToken, "/api/admin/finance/summary?from=19-12-2026", 400);
        get(adminToken, "/api/admin/finance/summary?from=2026-01-01&to=2026-12-31", 200);

        JsonNode one = get(adminToken, "/api/admin/payments/" + ref, 200);
        assertThat(one.get("buyerEmail").asText()).isEqualTo(emailOf(buyer));
        assertThat(one.get("commissionPaise").asLong()).isEqualTo(600);
        assertThat(one.get("sellerUserId").asLong()).isEqualTo(c.userId());
        get(adminToken, "/api/admin/payments/QP-ZZZZ-ZZZZ", 404);

        JsonNode filtered = get(adminToken, "/api/admin/payments?status=PAID&gateway=DEMO&limit=2", 200);
        assertThat(filtered.get("items").size()).isLessThanOrEqualTo(2);
        filtered.get("items").forEach(i -> {
            assertThat(i.get("status").asText()).isEqualTo("PAID");
            assertThat(i.get("gateway").asText()).isEqualTo("DEMO");
        });
        assertThat(get(adminToken, "/api/admin/payments?gateway=STRIPE&status=PAID&limit=100", 200).toString()).doesNotContain("\"ref\":\"" + ref + "\"");
        get(adminToken, "/api/admin/payments?status=BOGUS", 400);

        MockHttpServletResponse csv = raw(adminToken, "/api/admin/payments/export.csv?gateway=DEMO");
        assertThat(csv.getStatus()).isEqualTo(200);
        assertThat(csv.getContentType()).contains("text/csv");
        assertThat(csv.getContentAsString()).contains(ref);
        assertThat(raw(buyer.token(), "/api/admin/payments/export.csv").getStatus()).isEqualTo(403);
        get(adminToken, "/api/admin/settlements?limit=5", 200);
        get(buyer.token(), "/api/admin/settlements", 403);
    }

    @Test
    void platformQuizzesCanBeSoldWithAFullCommissionAndSoldQuizzesCannotBeDeleted() throws Exception {
        post(null, "/api/payments/stripe/webhook", "{}", 404); // DEMO has no webhook
        long quiz = publishedPaid(adminToken, "Platform paid " + uniq("pp"), 2000);
        Person buyer = registerUser();
        String ref = ref(post(buyer.token(), "/api/quizzes/" + quiz + "/checkout", null, 200));
        post(buyer.token(), "/api/payments/demo/" + ref + "/complete", null, 200);

        // the platform keeps everything: commission 100 %, nobody to pay out, no creator earning
        assertThat(money("select commission_paise from payment where public_ref = ?", ref)).isEqualTo(2000);
        assertThat(money("select seller_amount_paise from payment where public_ref = ?", ref)).isZero();
        assertThat(count("select count(*) from creator_earning ce join payment p on p.id = ce.payment_id where p.public_ref = ?", ref)).isZero();
        assertThat(get(adminToken, "/api/admin/payments/" + ref, 200).get("sellerUserId").isNull()).isTrue();
        assertThat(get(buyer.token(), "/api/question/?quizId=" + quiz, 200)).hasSize(1);

        // a quiz with payments is never deleted (409, not a database error)
        delete(adminToken, "/api/quiz/" + quiz, 409);
        assertThat(count("select count(*) from quizzes where quiz_id = ?", quiz)).isEqualTo(1);
    }
}
