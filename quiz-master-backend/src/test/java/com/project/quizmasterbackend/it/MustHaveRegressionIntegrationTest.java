package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.NotificationService;
import com.project.quizmasterbackend.services.ExamAutoSubmitter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * The eight cases TESTING_STRATEGY says must never regress, on the real PostgreSQL schema "it_test". Adapted to what this application does:
 * a second submit is answered with the same result (200, nothing changes) instead of a 409, and the 409s are the closed attempt, the used-up
 * attempts and the replayed webhook (answered 200 "duplicate"). The payment cases run with the REAL Stripe adapter and a fake test secret, and
 * every signature is computed here the way Stripe does it (HMAC-SHA256 of "timestamp.body").
 */
@org.junit.jupiter.api.Tag("integration")
@org.springframework.boot.test.context.SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "spring.datasource.hikari.maximum-pool-size=4",
        "app.bootstrap.admin-username=",
        "app.public-base-url=https://quiz.example",
        "app.frontend.index-path=target/learning-seo-index.html",
        "app.learning.home-cache-seconds=0",
        "app.payments.stripe.secret-key=sk_test_fake_key_for_regression_tests_only",
        "app.payments.stripe.webhook-secret=whsec_fake_secret_for_regression_tests_only"
})
class MustHaveRegressionIntegrationTest extends ReportsTestBase {

    static final String WEBHOOK_SECRET = "whsec_fake_secret_for_regression_tests_only";

    @Autowired ExamAutoSubmitter autoSubmitter;
    @SpyBean NotificationService notificationSpy;
    @SpyBean EmailService emailSpy;

    @BeforeAll
    void world() throws Exception {
        a = newCollege();
        b = newCollege();
        dA1 = dept(a, "Alpha");
        dB = dept(b, "Gamma");
        tA1 = member(a, "TEACHER", dA1);
        sA1 = member(a, "STUDENT", dA1);
        sA2 = member(a, "STUDENT", dA1);
        tB = member(b, "TEACHER", dB);
        sB = member(b, "STUDENT", dB);
    }

    private JsonNode start(String token, long quizId, int status) throws Exception {
        return post(token, "/api/attempts", Map.of("quizId", quizId), status);
    }

    private long questionId(JsonNode attempt, int index) {
        return attempt.get("questions").get(index).get("id").asLong();
    }

    private long optionId(JsonNode question, String text) {
        for (JsonNode o : question.get("options")) if (o.get("text").asText().equals(text)) return o.get("id").asLong();
        throw new AssertionError("no option " + text);
    }

    // ------------------------------------------------------------------ 1. nothing secret reaches a student before the result is published

    @Test
    void case1_aStudentNeverReceivesTheAnswerKeyOrTheExplanationBeforePublication() throws Exception {
        long quiz = quiz(a.admin().token(), List.of(dA1), Map.of("holdResults", true));
        JsonNode attempt = start(sA1.token(), quiz, 200);
        long id = attempt.get("id").asLong();
        notSecret(attempt);
        JsonNode q0 = attempt.get("questions").get(0);
        notSecret(put(sA1.token(), "/api/attempts/" + id + "/answers/" + q0.get("id").asLong(), Map.of("selectedOptionIds", List.of(optionId(q0, "Beta"))), 200));
        JsonNode done = post(sA1.token(), "/api/attempts/" + id + "/submit", null, 200);
        notSecret(done);
        notSecret(get(sA1.token(), "/api/attempts/" + id, 200));
        notSecret(get(sA1.token(), "/api/me/attempts", 200));
        notSecret(get(sA1.token(), "/api/me/exams", 200));
        // the review and the result card are closed until the examiner publishes
        for (String path : List.of("/review", "/result-card")) {
            MockHttpServletResponse r = raw(sA1.token(), "/api/attempts/" + id + path);
            assertThat(r.getStatus()).as(path).isBetween(400, 499);
            assertThat(r.getContentAsString(StandardCharsets.UTF_8)).doesNotContain("Because Beta").doesNotContain("\"correct\"");
        }
        assertThat(raw(sA1.token(), "/api/attempts/" + id + "/result-card.pdf").getStatus()).isBetween(400, 499);
        // after publication the same student does get the review, with the explanation
        post(a.admin().token(), "/api/org/quizzes/" + quiz + "/results/publish", Map.of(), 200);
        assertThat(get(sA1.token(), "/api/attempts/" + id + "/review", 200).toString()).contains("Because Beta");
    }

    private void notSecret(JsonNode node) {
        String text = node.toString();
        assertThat(text).doesNotContainPattern("\"correct\":(true|false)").doesNotContain("Because Beta").doesNotContain("\"explanation\"")
                .doesNotContain("acceptedAnswers").doesNotContain("isCorrect").doesNotContain("autoMarks");
    }

    // ------------------------------------------------------------------ 2. one student cannot touch another's attempt

    @Test
    void case2_aStudentCannotReadSaveSubmitOrStartAsAnotherUser() throws Exception {
        long quiz = quiz(a.admin().token(), List.of(dA1), Map.of());
        long other = quiz(b.admin().token(), List.of(dB), Map.of());
        JsonNode mine = start(sA1.token(), quiz, 200);
        long id = mine.get("id").asLong();
        long q = questionId(mine, 0);
        String base = "/api/attempts/" + id;
        for (String token : List.of(sA2.token(), sB.token(), tA1.token(), a.admin().token(), adminToken)) {
            String who = token.substring(0, 6);
            assertThat(raw(token, base).getStatus()).as("read by %s", who).isEqualTo(404);
            send(HttpMethod.PUT, token, base + "/answers/" + q, Map.of("visited", true), 404);
            send(HttpMethod.PUT, token, base + "/answers", Map.of("answers", List.of(Map.of("questionId", q, "visited", true))), 404);
            send(HttpMethod.POST, token, base + "/events", Map.of("events", List.of(Map.of("type", "TAB_HIDDEN"))), 404);
            send(HttpMethod.POST, token, base + "/submit", null, 404);
            assertThat(raw(token, base + "/review").getStatus()).isEqualTo(404);
            // the staff of the owning college may ask for the card of a finished attempt, but a running one is "not ready" (409) for them; nobody else gets past 404
            boolean staffOfTheCollege = token.equals(tA1.token()) || token.equals(a.admin().token());
            assertThat(raw(token, base + "/result-card").getStatus()).isEqualTo(staffOfTheCollege ? 409 : 404);
        }
        assertThat(str("select status from quiz_attempt where id = ?", id)).isEqualTo("IN_PROGRESS");
        assertThat(count("select count(*) from attempt_answer where attempt_id = ?", id)).isZero();
        // a student of the other college cannot start the quiz of this college, nor a student here the quiz of the other college
        int before = count("select count(*) from quiz_attempt where quiz_id in (?, ?)", quiz, other);
        send(HttpMethod.POST, sB.token(), "/api/attempts", Map.of("quizId", quiz), 404);
        send(HttpMethod.POST, sA1.token(), "/api/attempts", Map.of("quizId", other), 404);
        assertThat(count("select count(*) from quiz_attempt where quiz_id in (?, ?)", quiz, other)).isEqualTo(before);
        // the owner still can
        put(sA1.token(), base + "/answers/" + q, Map.of("visited", true), 200);
    }

    private String str(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    // ------------------------------------------------------------------ 3. registration ignores everything but the profile and the password

    @Test
    void case3_registerIgnoresAnIdAnyRolesAndTheActiveFlag() throws Exception {
        String user = uniq("rg");
        Map<String, Object> body = new java.util.HashMap<>(Map.of("firstName", "Reg", "lastName", "Ister", "username", user, "password", PW, "email", user + "@example.test"));
        body.put("userId", 1);
        body.put("id", 1);
        body.put("roles", List.of("ADMIN"));
        body.put("role", "ADMIN");
        body.put("active", false);
        body.put("enabled", false);
        body.put("isActive", false);
        body.put("mustChangePassword", false);
        body.put("emailVerified", true);
        post(null, "/api/register", body, 200);
        assertThat(count("select count(*) from users where username = ? and user_id <> 1 and is_active = true", user)).isEqualTo(1);
        assertThat(str("select string_agg(ur.role_id, ',') from user_role ur join users u on u.user_id = ur.user_id where u.username = ?", user)).isEqualTo("USER");
        String token = login(user, PW).get("jwtToken").asText();
        get(token, "/api/admin/users", 403);
    }

    // ------------------------------------------------------------------ 4. scores add up, foreign answers are refused, a second submit changes nothing

    @Test
    void case4_aScoreNeverExceedsTheTotalForeignAnswersAreRefusedAndASecondSubmitChangesNothing() throws Exception {
        long quiz = quiz(a.admin().token(), List.of(dA1), Map.of("maxAttempts", 1));
        long foreignQuiz = quiz(a.admin().token(), List.of(dA1), Map.of());
        JsonNode foreign = start(sA2.token(), foreignQuiz, 200);

        JsonNode mine = start(sA1.token(), quiz, 200);
        long id = mine.get("id").asLong();
        JsonNode q0 = mine.get("questions").get(0);
        JsonNode q1 = mine.get("questions").get(1);
        String base = "/api/attempts/" + id;
        // a question of another quiz, and an option of another question, are not accepted and leave no trace
        long foreignQuestion = questionId(foreign, 0);
        send(HttpMethod.PUT, sA1.token(), base + "/answers/" + foreignQuestion, Map.of("visited", true), 404);
        send(HttpMethod.PUT, sA1.token(), base + "/answers", Map.of("answers", List.of(Map.of("questionId", foreignQuestion, "visited", true))), 404);
        int status = rawPut(sA1.token(), base + "/answers/" + q0.get("id").asLong(), Map.of("selectedOptionIds", List.of(optionId(foreign.get("questions").get(0), "Beta"))));
        assertThat(status).isBetween(400, 422);
        assertThat(count("select count(*) from attempt_answer where attempt_id = ? and question_id = ?", id, foreignQuestion)).isZero();
        // every answer right, then the total is exactly the maximum and never above it
        put(sA1.token(), base + "/answers/" + q0.get("id").asLong(), Map.of("selectedOptionIds", List.of(optionId(q0, "Beta"))), 200);
        put(sA1.token(), base + "/answers/" + q1.get("id").asLong(), Map.of("selectedOptionIds", List.of(optionId(q1, "Beta"))), 200);
        post(sA1.token(), base + "/submit", null, 200);
        BigDecimal score = jdbc.queryForObject("select score from quiz_attempt where id = ?", BigDecimal.class, id);
        BigDecimal max = jdbc.queryForObject("select max_score from quiz_attempt where id = ?", BigDecimal.class, id);
        assertThat(max).isEqualByComparingTo("10");
        assertThat(score).isLessThanOrEqualTo(max).isEqualByComparingTo(max);
        // a second submit is the same answer, not a second marking; saving after the submit is refused with 409; no second attempt exists
        String submittedAt = str("select submitted_at::text from quiz_attempt where id = ?", id);
        assertThat(post(sA1.token(), base + "/submit", null, 200).get("status").asText()).isIn("PUBLISHED", "EVALUATED", "SUBMITTED");
        assertThat(str("select submitted_at::text from quiz_attempt where id = ?", id)).isEqualTo(submittedAt);
        assertThat(jdbc.queryForObject("select score from quiz_attempt where id = ?", BigDecimal.class, id)).isEqualByComparingTo(score);
        assertThat(code(put(sA1.token(), base + "/answers/" + q0.get("id").asLong(), Map.of("selectedOptionIds", List.of(optionId(q0, "Alpha"))), 409))).isEqualTo("ATTEMPT_CLOSED");
        assertThat(code(start(sA1.token(), quiz, 409))).isEqualTo("ATTEMPTS_EXHAUSTED");
        assertThat(count("select count(*) from quiz_attempt where quiz_id = ? and user_id = ?", quiz, sA1.id())).isEqualTo(1);
        // every stored score of every attempt in the schema is within its maximum
        assertThat(count("select count(*) from quiz_attempt where score > max_score")).isZero();
    }

    private int rawPut(String token, String url, Object body) throws Exception {
        var b = request(HttpMethod.PUT, java.net.URI.create(url)).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(b).andReturn().getResponse().getStatus();
    }

    // ------------------------------------------------------------------ 5. after the deadline and the grace the server closes the attempt

    @Test
    void case5_anAttemptPastItsDeadlineAndGraceIsClosedAndMarkedByTheServer() throws Exception {
        long quiz = quiz(a.admin().token(), List.of(dA1), Map.of());
        JsonNode attempt = start(sA2.token(), quiz, 200);
        long id = attempt.get("id").asLong();
        JsonNode q0 = attempt.get("questions").get(0);
        put(sA2.token(), "/api/attempts/" + id + "/answers/" + q0.get("id").asLong(), Map.of("selectedOptionIds", List.of(optionId(q0, "Beta"))), 200);
        jdbc.update("update quiz_attempt set started_at = now() - interval '2 hour', deadline_at = now() - interval '1 hour' where id = ?", id);
        assertThat(code(put(sA2.token(), "/api/attempts/" + id + "/answers/" + q0.get("id").asLong(), Map.of("visited", true), 409))).isEqualTo("ATTEMPT_CLOSED");
        assertThat(autoSubmitter.runOnce()).isGreaterThanOrEqualTo(1);
        assertThat(str("select submit_reason from quiz_attempt where id = ?", id)).isEqualTo("AUTO_SERVER");
        assertThat(str("select status from quiz_attempt where id = ?", id)).isIn("EVALUATED", "PUBLISHED");
        assertThat(jdbc.queryForObject("select score from quiz_attempt where id = ?", BigDecimal.class, id)).isEqualByComparingTo("5");
    }

    // ------------------------------------------------------------------ 6. a teacher of one college gets nothing of another college

    @Test
    void case6_aTeacherOfCollegeBGetsA404ForEveryResourceOfCollegeA() throws Exception {
        long quizA = quiz(a.admin().token(), List.of(dA1), Map.of());
        JsonNode taken = start(sA1.token(), quizA, 200);
        long attempt = taken.get("id").asLong();
        post(sA1.token(), "/api/attempts/" + attempt + "/submit", null, 200);
        long membershipA = jdbc.queryForObject("select id from membership where user_id = ? and organisation_id = ?", Long.class, sA1.id(), a.id());
        long question = post(a.admin().token(), "/api/org/questions", single("College A question " + uniq("q")), 200).get("id").asLong();
        String t = tB.token();
        for (String url : List.of("/api/org/quizzes/" + quizA, "/api/org/quizzes/" + quizA + "/questions", "/api/org/quizzes/" + quizA + "/attempts",
                "/api/org/quizzes/" + quizA + "/attempts/live", "/api/org/quizzes/" + quizA + "/results/summary", "/api/org/quizzes/" + quizA + "/assignments",
                "/api/org/attempts/" + attempt, "/api/org/students/" + sA1.id() + "/results", "/api/org/questions/" + question)) {
            assertThat(raw(t, url).getStatus()).as(url).isEqualTo(404);
        }
        assertThat(raw(t, "/api/org/quizzes/" + quizA + "/results.csv").getStatus()).isEqualTo(404);
        send(HttpMethod.POST, t, "/api/org/quizzes/" + quizA + "/results/publish", Map.of(), 404);
        send(HttpMethod.POST, t, "/api/org/attempts/" + attempt + "/certificate", null, 404);
        send(HttpMethod.POST, t, "/api/org/quizzes/" + quizA + "/unpublish", null, 404);
        // what the teacher is simply not allowed to do at all stays a 403, and the lists show only their own college
        get(t, "/api/org/members/" + membershipA, 403);
        assertThat(ids(get(t, "/api/org/quizzes?limit=100", 200), "id")).doesNotContain(String.valueOf(quizA));
        assertThat(ids(get(t, "/api/org/questions?limit=100", 200), "id")).doesNotContain(String.valueOf(question));
        assertThat(str("select status from quizzes where quiz_id = ?", quizA)).isEqualTo("PUBLISHED");
    }

    // ------------------------------------------------------------------ 7. money moves only on a verified webhook, and only once

    @Test
    void case7_aPaymentIsPaidOnlyByAVerifiedWebhookAndAReplayIsHarmless() throws Exception {
        Creator seller = newCreator();
        Person buyer = registerUser();
        long quiz = draftPaid(seller.token(), "Webhook quiz " + uniq("wq"), 10000);
        String ref = uniq("wh");
        String session = "cs_test_" + ref;
        jdbc.update("insert into payment (public_ref, user_id, quiz_id, seller_user_id, amount_paise, currency, gateway, status, gateway_session_id, commission_rate, "
                + "commission_paise, seller_amount_paise, idempotency_key) values (?, ?, ?, ?, 10000, 'INR', 'STRIPE', 'PENDING', ?, 20, 2000, 8000, ?)",
                ref, buyer.id(), quiz, seller.userId(), session, "idem-" + ref);
        String eventId = "evt_" + ref;
        String payload = event(eventId, "checkout.session.completed", "{\"id\":\"" + session + "\",\"client_reference_id\":\"" + ref
                + "\",\"payment_status\":\"paid\",\"amount_total\":10000,\"currency\":\"inr\",\"payment_intent\":\"pi_" + ref + "\"}");
        long now = Instant.now().getEpochSecond();

        // the browser cannot confirm a payment itself: the demo confirmation does not exist under the real gateway
        post(buyer.token(), "/api/payments/demo/" + ref + "/complete", null, 404);
        assertThat(paymentStatus(ref)).isEqualTo("PENDING");

        // nothing that fails the signature changes anything: no header, a made-up one, another secret, a changed body, an old timestamp
        assertThat(webhook(payload, null)).isEqualTo(400);
        assertThat(webhook(payload, "t=" + now + ",v1=" + "0".repeat(64))).isEqualTo(400);
        assertThat(webhook(payload, header(now, payload, "whsec_some_other_secret"))).isEqualTo(400);
        assertThat(webhook(payload.replace("10000", "1"), header(now, payload, WEBHOOK_SECRET))).isEqualTo(400);
        assertThat(webhook(payload, header(now - 3600, payload, WEBHOOK_SECRET))).isEqualTo(400);
        assertThat(webhook(payload, "v1=" + "a".repeat(64))).isEqualTo(400);
        assertThat(webhook(payload, "garbage")).isEqualTo(400);
        assertThat(paymentStatus(ref)).isEqualTo("PENDING");
        assertThat(count("select count(*) from payment_event where gateway_event_id = ?", eventId)).isZero();
        assertThat(count("select count(*) from creator_earning where payment_id = (select id from payment where public_ref = ?)", ref)).isZero();

        // a correctly signed event for a wrong amount does not pay it
        String wrong = event("evt_wrong_" + ref, "checkout.session.completed", "{\"id\":\"" + session + "\",\"client_reference_id\":\"" + ref
                + "\",\"payment_status\":\"paid\",\"amount_total\":100,\"currency\":\"inr\",\"payment_intent\":\"pi_w" + ref + "\"}");
        assertThat(webhook(wrong, header(now, wrong, WEBHOOK_SECRET))).isEqualTo(200);
        assertThat(paymentStatus(ref)).isEqualTo("PENDING");

        // the correctly signed event pays it once; the same delivery again is answered "duplicate" and books nothing twice
        MockHttpServletResponse first = webhookResponse(payload, header(now, payload, WEBHOOK_SECRET));
        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(first.getContentAsString()).contains("\"duplicate\":false");
        assertThat(paymentStatus(ref)).isEqualTo("PAID");
        assertThat(count("select count(*) from creator_earning where payment_id = (select id from payment where public_ref = ?)", ref)).isEqualTo(1);
        long paidAt = jdbc.queryForObject("select extract(epoch from paid_at)::bigint from payment where public_ref = ?", Long.class, ref);
        MockHttpServletResponse replay = webhookResponse(payload, header(now + 5, payload, WEBHOOK_SECRET));
        assertThat(replay.getStatus()).isEqualTo(200);
        assertThat(replay.getContentAsString()).contains("\"duplicate\":true");
        assertThat(paymentStatus(ref)).isEqualTo("PAID");
        assertThat(count("select count(*) from creator_earning where payment_id = (select id from payment where public_ref = ?)", ref)).isEqualTo(1);
        assertThat(count("select count(*) from payment_event where gateway_event_id = ?", eventId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select extract(epoch from paid_at)::bigint from payment where public_ref = ?", Long.class, ref)).isEqualTo(paidAt);
        // a different event id for the same session (Stripe re-sent it as a new event) does not pay it a second time either
        String again = event("evt_again_" + ref, "checkout.session.completed", "{\"id\":\"" + session + "\",\"client_reference_id\":\"" + ref
                + "\",\"payment_status\":\"paid\",\"amount_total\":10000,\"currency\":\"inr\",\"payment_intent\":\"pi_" + ref + "\"}");
        assertThat(webhook(again, header(now, again, WEBHOOK_SECRET))).isEqualTo(200);
        assertThat(count("select count(*) from payment where public_ref = ? and status = 'PAID'", ref)).isEqualTo(1);
        assertThat(count("select count(*) from creator_earning where payment_id = (select id from payment where public_ref = ?)", ref)).isEqualTo(1);
        // the buyer now holds the quiz
        assertThat(get(buyer.token(), "/api/payments/" + ref, 200).get("status").asText()).isEqualTo("PAID");
    }

    private String paymentStatus(String ref) {
        return str("select status from payment where public_ref = ?", ref);
    }

    private static String event(String id, String type, String object) {
        return "{\"id\":\"" + id + "\",\"type\":\"" + type + "\",\"data\":{\"object\":" + object + "}}";
    }

    private static String header(long timestamp, String payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8)));
    }

    private int webhook(String payload, String signature) throws Exception {
        return webhookResponse(payload, signature).getStatus();
    }

    private MockHttpServletResponse webhookResponse(String payload, String signature) throws Exception {
        var b = request(HttpMethod.POST, java.net.URI.create("/api/payments/stripe/webhook")).contentType(MediaType.APPLICATION_JSON).content(payload.getBytes(StandardCharsets.UTF_8));
        if (signature != null) b.header("Stripe-Signature", signature);
        return mvc.perform(b).andReturn().getResponse();
    }

    // ------------------------------------------------------------------ 8. a mail problem never fails the student's submission

    @Test
    void case8_aMailOutageNeverFailsASubmissionOrThePublishingOfResults() throws Exception {
        long quiz = quiz(a.admin().token(), List.of(dA1), Map.of("holdResults", true));
        try {
            // every attempt to queue a mail now fails, as if the mail subsystem were down
            doThrow(new IllegalStateException("mail system down")).when(notificationSpy).send(any(), anyLong(), any());
            doThrow(new IllegalStateException("mail system down")).when(emailSpy).queue(any());
            JsonNode attempt = start(sA1.token(), quiz, 200);
            long id = attempt.get("id").asLong();
            JsonNode q0 = attempt.get("questions").get(0);
            put(sA1.token(), "/api/attempts/" + id + "/answers/" + q0.get("id").asLong(), Map.of("selectedOptionIds", List.of(optionId(q0, "Beta"))), 200);
            JsonNode done = post(sA1.token(), "/api/attempts/" + id + "/submit", null, 200);
            assertThat(done.get("status").asText()).isIn("SUBMITTED", "EVALUATED");
            assertThat(str("select status from quiz_attempt where id = ?", id)).isIn("SUBMITTED", "EVALUATED");
            assertThat(jdbc.queryForObject("select score from quiz_attempt where id = ?", BigDecimal.class, id)).isEqualByComparingTo("5");
            // the examiner publishes while mail is still down: the result is published, the student can read it
            JsonNode published = post(a.admin().token(), "/api/org/quizzes/" + quiz + "/results/publish", Map.of(), 200);
            assertThat(published.get("published").asInt()).isEqualTo(1);
            assertThat(str("select status from quiz_attempt where id = ?", id)).isEqualTo("PUBLISHED");
            get(sA1.token(), "/api/attempts/" + id + "/review", 200);
        } finally {
            reset(notificationSpy, emailSpy);
        }
    }
}
