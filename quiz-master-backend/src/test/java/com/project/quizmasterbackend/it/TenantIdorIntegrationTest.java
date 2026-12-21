package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 14b, item 2: one person reaching for another person's (or another college's, another creator's) objects by id. The world is the Phase 13 one
 * (two colleges, two creators, a plain user, a demo and a real sale, learning items in every place) from {@link ReportsTestBase}, so nothing is built twice.
 *
 * Already proven elsewhere, so not repeated here (see docs/quiz-master-audit/SECURITY_RECHECK.md for the full list):
 * attempts across students and colleges (ExamEngineIntegrationTest, QuizExamIntegrationTest), result cards, reviews and certificates (ResultsCardsIntegrationTest),
 * a buyer's payment, receipt and refund request (PaymentsDemoIntegrationTest), exports of another person (ExportsIntegrationTest), the report scopes
 * (ReportsTenantIntegrationTest), learning items and notes (LearningAccessIntegrationTest), members and departments (OrganisationIntegrationTest),
 * member imports (MemberImportIntegrationTest), question imports, questions and quizzes of another college (QuizCatalogIntegrationTest),
 * creator media (CreatorIntegrationTest). This class adds the creator-against-creator cases and the ones nobody had written down yet.
 */
@org.junit.jupiter.api.Tag("integration")
class TenantIdorIntegrationTest extends ReportsTestBase {

    long attemptOfU1;
    long attemptOfA1;

    @BeforeAll
    void world() throws Exception {
        buildWorld();
        attemptOfU1 = jdbc.queryForObject("select min(id) from quiz_attempt where quiz_id = ?", Long.class, quizC1);
        attemptOfA1 = jdbc.queryForObject("select min(id) from quiz_attempt where quiz_id = ?", Long.class, quizAId);
    }

    private Map<String, Object> quizBody() {
        return Map.of("title", "Hijack " + uniq("h"), "description", "x", "durationMinutes", 10);
    }

    /** The other tenant's object is not "forbidden", it simply is not there: 404 and no body that says it exists. */
    private void hidden(HttpMethod method, String token, String url, Object body) throws Exception {
        JsonNode res = send(method, token, url, body, 404);
        assertThat(res.toString()).doesNotContain("Hijack");
    }

    // ------------------------------------------------------------------ creator against creator

    @Test
    void oneCreatorCannotReadChangeOrPublishAnotherCreatorsQuiz() throws Exception {
        String other = c2.token();
        String base = "/api/org/quizzes/" + quizC1;
        hidden(HttpMethod.GET, other, base, null);
        hidden(HttpMethod.PUT, other, base, quizBody());
        hidden(HttpMethod.PUT, other, base + "/public-slug", Map.of("slug", "taken-" + uniq("s")));
        hidden(HttpMethod.POST, other, base + "/duplicate", null);
        hidden(HttpMethod.GET, other, base + "/questions", null);
        hidden(HttpMethod.POST, other, base + "/questions/new", mcq("Injected " + uniq("x")));
        for (String action : List.of("publish", "unpublish", "archive", "restore")) hidden(HttpMethod.POST, other, base + "/" + action, null);
        assertThat(ids(get(other, "/api/org/quizzes?limit=100", 200), "id")).doesNotContain(String.valueOf(quizC1));
        // and the other way round, on the paid quiz
        String base2 = "/api/org/quizzes/" + quizC2;
        hidden(HttpMethod.GET, c1.token(), base2, null);
        hidden(HttpMethod.POST, c1.token(), base2 + "/unpublish", null);
        hidden(HttpMethod.PUT, c1.token(), base2, quizBody());
        // college staff have no way into a creator's workspace either
        hidden(HttpMethod.GET, a.admin().token(), base, null);
        hidden(HttpMethod.POST, tA1.token(), base + "/unpublish", null);
        // nothing changed
        assertThat(jdbc.queryForObject("select status from quizzes where quiz_id = ?", String.class, quizC1)).isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForObject("select status from quizzes where quiz_id = ?", String.class, quizC2)).isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForObject("select title from quizzes where quiz_id = ?", String.class, quizC1)).isEqualTo(quizC1Title);
        assertThat(count("select count(*) from quiz_question where quiz_id = ?", quizC1)).isEqualTo(1);
    }

    @Test
    void oneCreatorCannotSeeTheAttemptsResultsOrStudentsOfAnother() throws Exception {
        String other = c2.token();
        String quiz = "/api/org/quizzes/" + quizC1;
        hidden(HttpMethod.GET, other, quiz + "/attempts", null);
        hidden(HttpMethod.GET, other, quiz + "/attempts/live", null);
        hidden(HttpMethod.POST, other, quiz + "/results/publish", null);
        hidden(HttpMethod.GET, other, quiz + "/results/summary", null);
        assertThat(raw(other, quiz + "/results.csv").getStatus()).isEqualTo(404);
        hidden(HttpMethod.POST, other, quiz + "/certificates", Map.of());
        hidden(HttpMethod.GET, other, "/api/org/attempts/" + attemptOfU1, null);
        hidden(HttpMethod.POST, other, "/api/org/attempts/" + attemptOfU1 + "/certificate", null);
        hidden(HttpMethod.GET, other, "/api/org/students/" + u1.id() + "/results", null);
        // the owner sees all of it
        get(c1.token(), quiz + "/attempts", 200);
        get(c1.token(), "/api/org/attempts/" + attemptOfU1, 200);
        // a college admin and a teacher have no way into a creator's workspace
        hidden(HttpMethod.GET, a.admin().token(), quiz + "/attempts", null);
        hidden(HttpMethod.GET, tA1.token(), "/api/org/attempts/" + attemptOfU1, null);
        hidden(HttpMethod.GET, a.admin().token(), "/api/org/students/" + u1.id() + "/results", null);
    }

    @Test
    void oneCreatorsQuestionBankIsPrivate() throws Exception {
        long question = post(c1.token(), "/api/org/questions", single("Private bank question " + uniq("pb")), 200).get("id").asLong();
        for (String token : List.of(c2.token(), a.admin().token(), b.admin().token(), tA1.token())) {
            hidden(HttpMethod.GET, token, "/api/org/questions/" + question, null);
            hidden(HttpMethod.PUT, token, "/api/org/questions/" + question, single("Hijacked"));
            hidden(HttpMethod.POST, token, "/api/org/questions/" + question + "/archive", null);
            hidden(HttpMethod.POST, token, "/api/org/questions/" + question + "/duplicate", null);
            assertThat(ids(get(token, "/api/org/questions?limit=100", 200), "id")).doesNotContain(String.valueOf(question));
        }
        get(c1.token(), "/api/org/questions/" + question, 200);
    }

    @Test
    void oneCreatorsLearningItemIsInvisibleToEveryoneElseWhileItIsADraft() throws Exception {
        long item = jdbc.queryForObject("select id from learning_item where title = ?", Long.class, itemC1);
        String base = "/api/learning/items/" + item;
        for (String token : List.of(c2.token(), a.admin().token(), tA1.token())) {
            hidden(HttpMethod.GET, token, base, null);
            hidden(HttpMethod.PUT, token, base, body("BLOG", "Hijacked " + uniq("h")));
            hidden(HttpMethod.DELETE, token, base, null);
            for (String action : List.of("submit", "publish", "unpublish", "archive", "unarchive", "draft")) hidden(HttpMethod.POST, token, base + "/" + action, null);
            assertThat(idsOf(get(token, "/api/learning/items?limit=100", 200))).doesNotContain(item);
            assertThat(raw(token, base + "/download").getStatus()).isEqualTo(404);
            assertThat(raw(token, base + "/cover").getStatus()).isEqualTo(404);
        }
        assertThat(status(item)).isEqualTo("DRAFT");
        get(c1.token(), base, 200);
        // a reader of the public site finds nothing of it
        assertThat(raw(null, "/api/public/learning/blog/" + slugOf(item)).getStatus()).isEqualTo(404);
    }

    @Test
    void creatorMediaIsPrivateToItsOwner() throws Exception {
        JsonNode up = upload(HttpMethod.POST, c1.token(), "/api/creator/media", "mine.png", "image/png", smallPng(), 200);
        String key = up.has("key") ? up.get("key").asText() : up.path("url").asText();
        assertThat(get(c1.token(), "/api/creator/media?limit=100", 200).toString()).contains("mine.png");
        assertThat(get(c2.token(), "/api/creator/media?limit=100", 200).toString()).doesNotContain(key).doesNotContain("mine.png");
        assertThat(key).isNotBlank();
    }

    @Test
    void earningsAndPaymentsBelongToTheSellerAndTheBuyerOnly() throws Exception {
        // c1 sold nothing: c2's two sales are nowhere in c1's money screens
        assertThat(get(c1.token(), "/api/creator/earnings?limit=100", 200).toString()).doesNotContain(demoRef).doesNotContain(realRef);
        assertThat(get(c2.token(), "/api/creator/earnings?limit=100", 200).toString()).contains("8000");
        // a payment can be read by the one who paid and by nobody else (the platform admin has its own screen), not even a creator or a college admin
        String url = "/api/payments/" + demoRef;
        get(buyerDemo.token(), url, 200);
        hidden(HttpMethod.GET, buyerReal.token(), url, null);
        hidden(HttpMethod.GET, u1.token(), url, null);
        for (String token : List.of(c1.token(), a.admin().token(), tA1.token(), sA1.token(), b.admin().token())) hidden(HttpMethod.GET, token, url, null);
        for (String token : List.of(c1.token(), buyerReal.token(), a.admin().token())) {
            assertThat(raw(token, url + "/receipt.pdf").getStatus()).isEqualTo(404);
            hidden(HttpMethod.POST, token, url + "/refund-requests", Map.of("reason", "not mine"));
            hidden(HttpMethod.POST, token, "/api/payments/demo/" + demoRef + "/complete", null);
        }
        // refund decisions and the finance screens are the platform admin's alone
        for (String token : List.of(c2.token(), buyerDemo.token(), a.admin().token())) {
            get(token, "/api/admin/refunds", 403);
            get(token, "/api/admin/payments/" + demoRef, 403);
            get(token, "/api/admin/finance/summary", 403);
            post(token, "/api/admin/payments/" + demoRef + "/refund", Map.of("reason", "x"), 403);
        }
        // the payment is still paid and nobody's refund slipped in
        assertThat(jdbc.queryForObject("select status from payment where public_ref = ?", String.class, demoRef)).isEqualTo("PAID");
        assertThat(count("select count(*) from refund r join payment p on p.id = r.payment_id where p.public_ref = ?", demoRef)).isZero();
        assertThat(count("select count(*) from refund r join payment p on p.id = r.payment_id where p.public_ref = ?", realRef)).isZero();
    }

    // ------------------------------------------------------------------ college against college

    @Test
    void anotherCollegeCannotSeeAResultListSummaryOrStudentHistory() throws Exception {
        String quiz = "/api/org/quizzes/" + quizAId;
        for (String token : List.of(b.admin().token(), tB.token())) {
            hidden(HttpMethod.GET, token, quiz + "/results/summary", null);
            assertThat(raw(token, quiz + "/results.csv").getStatus()).isEqualTo(404);
            hidden(HttpMethod.GET, token, quiz + "/attempts", null);
            hidden(HttpMethod.POST, token, quiz + "/certificates", Map.of());
            hidden(HttpMethod.GET, token, "/api/org/students/" + sA1.id() + "/results", null);
            hidden(HttpMethod.GET, token, "/api/org/attempts/" + attemptOfA1, null);
        }
        // a student of the other college has no staff screens at all
        get(sB.token(), quiz + "/results/summary", 403);
        get(sB.token(), "/api/org/attempts/" + attemptOfA1, 403);
        // and the college's own people still do
        get(a.admin().token(), quiz + "/results/summary", 200);
    }

    @Test
    void anotherCollegeCannotReadEditOrRemoveAMembersRecord() throws Exception {
        long membership = jdbc.queryForObject("select id from membership where user_id = ? and organisation_id = ?", Long.class, sA1.id(), a.id());
        String base = "/api/org/members/" + membership;
        hidden(HttpMethod.GET, b.admin().token(), base, null);
        hidden(HttpMethod.PUT, b.admin().token(), base, Map.of("firstName", "Hijack", "lastName", "Ed", "email", uniq("hj") + "@example.test"));
        hidden(HttpMethod.POST, b.admin().token(), base + "/remove", Map.of("reason", "x"));
        hidden(HttpMethod.POST, b.admin().token(), base + "/suspend", Map.of("reason", "x"));
        hidden(HttpMethod.PUT, b.admin().token(), base + "/departments", Map.of("departmentIds", List.of(dB)));
        assertThat(jdbc.queryForObject("select status from membership where id = ?", String.class, membership)).isEqualTo("ACTIVE");
        // teachers and students are not allowed to look at all
        get(tA1.token(), base, 403);
        get(sA1.token(), base, 403);
        get(a.admin().token(), base, 200);
        // the college audit log never shows the other college
        assertThat(get(b.admin().token(), "/api/org/audit-log?limit=100", 200).toString()).doesNotContain(sA1.username());
    }

    // ------------------------------------------------------------------ the old API

    @Test
    void theOldResultListShowsOnlyTheCallersOwnResultsWhateverIdIsAsked() throws Exception {
        JsonNode own = get(u1.token(), "/api/quizResult/?userId=" + u1.id(), 200);
        assertThat(get(u1.token(), "/api/quizResult/?userId=" + buyerDemo.id(), 200)).isEqualTo(own);
        assertThat(get(u1.token(), "/api/quizResult/?userId=987654321", 200)).isEqualTo(own);
        assertThat(get(buyerDemo.token(), "/api/quizResult/?userId=" + u1.id(), 200).toString()).isEqualTo(get(buyerDemo.token(), "/api/quizResult/?userId=" + buyerDemo.id(), 200).toString());
        // the list of everybody is for the platform admin only
        get(u1.token(), "/api/quizResult/all", 403);
        get(c1.token(), "/api/quizResult/all", 403);
        get(adminToken, "/api/quizResult/all", 200);
    }

    // ------------------------------------------------------------------ SEC-14: text typed into a search or filter is only data

    @Test
    void sqlInjectionPayloadsInSearchesAndFiltersAreOnlyData() throws Exception {
        List<String> payloads = List.of("'", "' OR '1'='1", "1; DROP TABLE quizzes; --", "%27%20OR%201%3D1--", "\\", "\u0000", "a' UNION SELECT username FROM users --");
        long quizzesBefore = count("select count(*) from quizzes");
        long usersBefore = count("select count(*) from users");
        for (String raw : payloads) {
            String q = java.net.URLEncoder.encode(raw, java.nio.charset.StandardCharsets.UTF_8);
            // never a 5xx (an error page would show the statement), never more rows than an honest search
            for (String url : List.of("/api/public/quizzes?q=" + q, "/api/public/learning?q=" + q, "/api/org/quizzes?q=" + q + "&limit=50",
                    "/api/org/questions?q=" + q + "&limit=50", "/api/learning/items?q=" + q + "&limit=50")) {
                String token = url.startsWith("/api/public") ? null : a.admin().token();
                int status = raw(token, url).getStatus();
                assertThat(status).as("%s", url).isLessThan(500);
            }
            for (String qs : List.of("quizId=" + q, "username=" + q, "status=" + q, "q=" + q)) {
                int status = raw(a.admin().token(), "/api/reports/results?limit=3&" + qs).getStatus();
                assertThat(status).as("report filter %s", qs).isBetween(200, 499);
            }
        }
        assertThat(count("select count(*) from quizzes")).isEqualTo((int) quizzesBefore);
        assertThat(count("select count(*) from users")).isEqualTo((int) usersBefore);
        // the classic always-true text does not widen the college admin's report
        JsonNode honest = get(a.admin().token(), "/api/reports/results?limit=100", 200);
        JsonNode attack = get(a.admin().token(), "/api/reports/results?limit=100&q=" + java.net.URLEncoder.encode("' OR '1'='1", java.nio.charset.StandardCharsets.UTF_8), 200);
        assertThat(attack.get("rows").size()).isLessThanOrEqualTo(honest.get("rows").size());
    }
}
