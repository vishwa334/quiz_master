package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.reports.DashboardService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 13 dashboards on the real schema: every number of every dashboard against the world built by {@link ReportsTestBase}, who may open which
 * dashboard, that a dashboard shows only the scope of its caller, and the short cache with its rate-limited refresh.
 */
class DashboardsIntegrationTest extends ReportsTestBase {

    @Autowired DashboardService dashboards;

    @BeforeAll
    void world() throws Exception {
        buildWorld();
    }

    @BeforeEach
    void freshCache() {
        dashboards.clearCache();
    }

    JsonNode dash(String token, String type, int status) throws Exception {
        return get(token, "/api/dashboards/" + type + "?refresh=true", status);
    }

    static final String TODAY_IST = "date_trunc('day', now() at time zone 'Asia/Kolkata') at time zone 'Asia/Kolkata'";

    // ------------------------------------------------------------------ the numbers

    @Test
    void collegeDashboardHasTheRightNumbersAndOnlyItsOwnCollege() throws Exception {
        JsonNode d = dash(a.admin().token(), "college", 200);
        assertThat(d.get("type").asText()).isEqualTo("college");
        assertThat(d.get("days").asInt()).isEqualTo(30);
        assertThat(d.get("cached").asBoolean()).isFalse();
        assertThat(d.get("updatedAtIst").asText()).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}");
        assertThat(d.get("from").asText()).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(metric(d, "collegeAdmins").asLong()).isEqualTo(1);
        assertThat(metric(d, "teachers").asLong()).isEqualTo(2);
        assertThat(metric(d, "students").asLong()).isEqualTo(3);
        assertThat(metric(d, "pendingMembers").asLong()).isZero();
        assertThat(metric(d, "quizzesPublished").asLong()).isEqualTo(3);
        assertThat(metric(d, "quizzesDraft").asLong()).isZero();
        assertThat(metric(d, "attempts").asLong()).isEqualTo(6);
        assertThat(metric(d, "averageScore").asDouble()).isEqualTo(41.67);
        assertThat(metric(d, "passRate").asDouble()).isEqualTo(33.33);
        assertThat(metric(d, "pendingEvaluations").asLong()).isZero();
        assertThat(metric(d, "learningPublished").asLong()).isZero();

        JsonNode attempts = series(d, "attempts");
        assertThat(attempts.get("points")).hasSize(30);
        assertThat(sum(attempts)).isEqualTo(6.0);
        assertThat(attempts.get("points").get(29).get("date").asText()).isEqualTo(d.get("to").asText());

        JsonNode depts = table(d, "departments").get("rows");
        assertThat(depts).hasSize(2);
        List<String> names = new ArrayList<>();
        depts.forEach(r -> names.add(r.get(0).asText()));
        assertThat(names).containsExactlyInAnyOrder(jdbc.queryForObject("select name from department where id = ?", String.class, dA1),
                jdbc.queryForObject("select name from department where id = ?", String.class, dA2));
        JsonNode first = null;
        for (JsonNode r : depts) if (r.get(0).asText().equals(jdbc.queryForObject("select name from department where id = ?", String.class, dA1))) first = r;
        assertThat(first.get(1).asLong()).as("students").isEqualTo(2);
        assertThat(first.get(2).asLong()).as("teachers").isEqualTo(1);
        assertThat(first.get(3).asLong()).as("attempts").isEqualTo(5);
        assertThat(first.get(4).asDouble()).isEqualTo(40.0);

        JsonNode best = table(d, "topQuizzes").get("rows");
        assertThat(best.get(0).get(0).asText()).isEqualTo(quizT);
        assertThat(best.get(0).get(2).asDouble()).isEqualTo(100.0);
        JsonNode worst = table(d, "bottomQuizzes").get("rows");
        assertThat(worst.get(0).get(0).asText()).isEqualTo(quizR);
        assertThat(worst.get(0).get(1).asLong()).isEqualTo(3);
        assertThat(table(d, "recentActivity").get("rows").size()).isBetween(1, 10);

        // the other college never leaks in
        JsonNode other = dash(b.admin().token(), "college", 200);
        assertThat(metric(other, "students").asLong()).isEqualTo(1);
        assertThat(metric(other, "teachers").asLong()).isEqualTo(1);
        assertThat(metric(other, "attempts").asLong()).isEqualTo(1);
        assertThat(metric(other, "quizzesPublished").asLong()).isEqualTo(1);
        assertThat(metric(other, "passRate").asDouble()).isEqualTo(100.0);
        assertThat(table(other, "departments").get("rows")).hasSize(1);
        assertThat(table(other, "topQuizzes").get("rows")).hasSize(1);
        assertThat(table(other, "topQuizzes").get("rows").get(0).get(0).asText()).isEqualTo(quizB);
    }

    @Test
    void teacherDashboardCoversOnlyTheirDepartmentsAndFindsStudentsAtRisk() throws Exception {
        JsonNode t1 = dash(tA1.token(), "teacher", 200);
        assertThat(metric(t1, "quizzesPublished").asLong()).as("only the quizzes they wrote").isEqualTo(1);
        assertThat(metric(t1, "students").asLong()).isEqualTo(2);
        assertThat(metric(t1, "attempts").asLong()).isEqualTo(5);
        assertThat(metric(t1, "averageScore").asDouble()).isEqualTo(40.0);
        assertThat(metric(t1, "passRate").asDouble()).isEqualTo(40.0);
        assertThat(metric(t1, "pendingEvaluations").asLong()).isZero();
        assertThat(metric(t1, "atRisk").asLong()).isEqualTo(1);
        JsonNode risk = table(t1, "atRiskStudents").get("rows");
        assertThat(risk).hasSize(1);
        assertThat(risk.get(0).get(1).asText()).isEqualTo(sA3.username());
        assertThat(risk.get(0).get(2).asDouble()).isEqualTo(0.0);
        assertThat(sum(series(t1, "attempts"))).isEqualTo(5.0);
        JsonNode byQuiz = table(t1, "averageByQuiz").get("rows");
        assertThat(byQuiz).hasSize(3);
        assertThat(byQuiz.get(0).get(0).asText()).as("most attempts first").isEqualTo(quizR);

        JsonNode t2 = dash(tA2.token(), "teacher", 200);
        assertThat(metric(t2, "quizzesPublished").asLong()).isZero();
        assertThat(metric(t2, "students").asLong()).isEqualTo(1);
        assertThat(metric(t2, "attempts").asLong()).isEqualTo(1);
        assertThat(metric(t2, "averageScore").asDouble()).isEqualTo(50.0);
        assertThat(metric(t2, "passRate").asDouble()).isEqualTo(0.0);
        assertThat(metric(t2, "atRisk").asLong()).as("one failed attempt is not three").isZero();
        assertThat(table(t2, "atRiskStudents").get("rows")).isEmpty();

        JsonNode tb = dash(tB.token(), "teacher", 200);
        assertThat(metric(tb, "attempts").asLong()).isEqualTo(1);
        assertThat(metric(tb, "students").asLong()).isEqualTo(1);
    }

    @Test
    void studentDashboardShowsOnlyTheirOwnPublishedResults() throws Exception {
        JsonNode s1 = dash(sA1.token(), "student", 200);
        assertThat(s1.get("title").asText()).isEqualTo("My results");
        assertThat(metric(s1, "attempts").asLong()).isEqualTo(2);
        assertThat(metric(s1, "averageScore").asDouble()).isEqualTo(100.0);
        assertThat(metric(s1, "passRate").asDouble()).isEqualTo(100.0);
        assertThat(metric(s1, "bestScore").asDouble()).isEqualTo(100.0);
        assertThat(metric(s1, "bestGrade").asText()).isEqualTo("A+");
        assertThat(metric(s1, "certificates").asLong()).isZero();
        assertThat(table(s1, "lastResults").get("rows")).hasSize(2);
        assertThat(series(s1, "lastResults").get("points")).hasSize(2);
        assertThat(table(s1, "byCategory").get("rows")).hasSize(1);

        JsonNode s3 = dash(sA3.token(), "student", 200);
        assertThat(metric(s3, "attempts").asLong()).isEqualTo(3);
        assertThat(metric(s3, "averageScore").asDouble()).isEqualTo(0.0);
        assertThat(metric(s3, "passRate").asDouble()).isEqualTo(0.0);

        JsonNode plain = dash(u1.token(), "student", 200);
        assertThat(metric(plain, "attempts").asLong()).isEqualTo(1);
        JsonNode nobody = dash(buyerDemo.token(), "student", 200);
        assertThat(metric(nobody, "attempts").asLong()).isZero();
        assertThat(metric(nobody, "averageScore").isNull()).as("no results, no average").isTrue();
        assertThat(table(nobody, "lastResults").get("rows")).isEmpty();
        // a teacher can open their own (empty) student dashboard too
        assertThat(metric(dash(tA1.token(), "student", 200), "attempts").asLong()).isZero();

        // a hidden-grade quiz hides the best grade from the student
        College own = newCollege();
        long d = dept(own, "Hide");
        Member s = member(own, "STUDENT", d);
        take(s.token(), quiz(own.admin().token(), List.of(d), java.util.Map.of("showGrades", false)), 2);
        JsonNode hidden = dash(s.token(), "student", 200);
        assertThat(metric(hidden, "bestScore").asDouble()).isEqualTo(100.0);
        assertThat(metric(hidden, "bestGrade").isNull()).isTrue();
    }

    @Test
    void creatorDashboardKeepsDemoAndRealMoneyApart() throws Exception {
        JsonNode d2 = dash(c2.token(), "creator", 200);
        assertThat(metric(d2, "quizzesPublished").asLong()).isEqualTo(1);
        assertThat(metric(d2, "attempts").asLong()).isZero();
        assertThat(metric(d2, "sales").asLong()).as("real sales in the period").isEqualTo(1);
        assertThat(metric(d2, "grossSales").asDouble()).isEqualTo(100.0);
        assertThat(metric(d2, "netEarnings").asDouble()).isEqualTo(80.0);
        assertThat(metric(d2, "held").asDouble()).isEqualTo(80.0);
        assertThat(metric(d2, "available").asDouble()).isZero();
        assertThat(metric(d2, "paidOut").asDouble()).isZero();
        assertThat(metric(d2, "demoSales").asLong()).isEqualTo(1);
        long demoNet = money("select coalesce(sum(e.net_paise), 0) from creator_earning e join payment p on p.id = e.payment_id where e.seller_user_id = ? and p.gateway = 'DEMO'", c2.userId());
        assertThat(demoNet).isGreaterThan(0);
        assertThat(metric(d2, "demoEarnings").asDouble()).isEqualTo(demoNet / 100.0);
        assertThat(sum(series(d2, "sales"))).as("the chart counts real money only").isEqualTo(100.0);

        JsonNode d1 = dash(c1.token(), "creator", 200);
        assertThat(metric(d1, "quizzesPublished").asLong()).isEqualTo(1);
        assertThat(metric(d1, "attempts").asLong()).isEqualTo(1);
        assertThat(metric(d1, "sales").asLong()).as("another creator's sales never show").isZero();
        assertThat(metric(d1, "grossSales").asDouble()).isZero();
        assertThat(metric(d1, "demoSales").asLong()).isZero();
        assertThat(metric(d1, "netEarnings").asDouble()).isZero();
        assertThat(table(d1, "topQuizzes").get("rows")).hasSize(1);
        assertThat(table(d1, "topQuizzes").get("rows").get(0).get(0).asText()).isEqualTo(quizC1Title);
    }

    @Test
    void platformDashboardAgreesWithTheDatabase() throws Exception {
        JsonNode d = get(adminToken, "/api/dashboards/platform?days=1&refresh=true", 200);
        assertThat(d.get("days").asInt()).isEqualTo(1);
        assertThat(d.get("from").asText()).isEqualTo(d.get("to").asText());
        assertThat(metric(d, "users").asLong()).isEqualTo(count("select count(*) from users"));
        assertThat(metric(d, "collegesActive").asLong()).isEqualTo(count("select count(*) from organisation where type = 'COLLEGE' and status = 'ACTIVE'"));
        assertThat(metric(d, "collegesPending").asLong()).isEqualTo(count("select count(*) from organisation where type = 'COLLEGE' and status = 'APPLIED'"));
        assertThat(metric(d, "creators").asLong()).isEqualTo(count("select count(distinct user_id) from membership where role = 'CREATOR' and status = 'ACTIVE'"));
        assertThat(metric(d, "teachers").asLong()).isEqualTo(count("select count(distinct user_id) from membership where role = 'TEACHER' and status = 'ACTIVE'"));
        assertThat(metric(d, "students").asLong()).isEqualTo(count("select count(distinct user_id) from membership where role = 'STUDENT' and status = 'ACTIVE'"));
        assertThat(metric(d, "quizzesPublished").asLong()).isEqualTo(count("select count(*) from quizzes where status = 'PUBLISHED'"));
        assertThat(metric(d, "quizzesDraft").asLong()).isEqualTo(count("select count(*) from quizzes where status = 'DRAFT'"));
        assertThat(metric(d, "quizzesPublic").asLong()).isEqualTo(count("select count(*) from quizzes where status = 'PUBLISHED' and visibility = 'PUBLIC'"));
        assertThat(metric(d, "learningPublished").asLong()).isEqualTo(count("select count(*) from learning_item where status = 'PUBLISHED'"));
        int today = count("select count(*) from quiz_attempt where status <> 'IN_PROGRESS' and started_at >= " + TODAY_IST);
        assertThat(today).isGreaterThanOrEqualTo(8);
        assertThat(metric(d, "attempts").asLong()).isEqualTo(today);
        assertThat(sum(series(d, "attempts"))).isEqualTo((double) today);
        assertThat(sum(series(d, "signups"))).isEqualTo((double) count("select count(*) from users where created_at >= " + TODAY_IST));
        long real = money("select coalesce(sum(amount_paise), 0) from payment where gateway <> 'DEMO' and status in ('PAID', 'PARTIALLY_REFUNDED', 'REFUNDED') and paid_at >= " + TODAY_IST);
        assertThat(real).isGreaterThanOrEqualTo(10000);
        assertThat(metric(d, "grossSales").asDouble()).as("demo payments are not counted").isEqualTo(real / 100.0);
        assertThat(metric(d, "paidSales").asLong()).isEqualTo(count("select count(*) from payment where gateway <> 'DEMO' and status in ('PAID', 'PARTIALLY_REFUNDED', 'REFUNDED') and paid_at >= " + TODAY_IST));
        assertThat(sum(series(d, "sales"))).isEqualTo(real / 100.0);
        assertThat(metric(d, "commission").asDouble()).isEqualTo(money("select coalesce(sum(commission_paise), 0) from payment where gateway <> 'DEMO' and status in ('PAID', 'PARTIALLY_REFUNDED', 'REFUNDED') and paid_at >= " + TODAY_IST) / 100.0);
        assertThat(metric(d, "emailsSent").asLong()).isEqualTo(count("select count(*) from email_outbox where status = 'SENT' and created_at >= " + TODAY_IST));
        assertThat(metric(d, "emailsFailed").asLong()).isEqualTo(count("select count(*) from email_outbox where status = 'FAILED' and created_at >= " + TODAY_IST));
        assertThat(d.get("metrics")).hasSize(20);

        for (String top : new String[]{"topQuizzes", "topCreators", "topColleges"}) {
            JsonNode rows = table(d, top).get("rows");
            assertThat(rows.size()).as(top).isBetween(1, 5);
            long previous = Long.MAX_VALUE;
            for (JsonNode r : rows) {
                long n = r.get(r.size() - 1).asLong();
                assertThat(n).as(top + " is sorted").isLessThanOrEqualTo(previous);
                previous = n;
            }
        }
        long collegeA = jdbc.queryForObject("select count(*) from quiz_attempt a where a.organisation_id = ? and a.status <> 'IN_PROGRESS'", Long.class, a.id());
        String nameA = jdbc.queryForObject("select name from organisation where id = ?", String.class, a.id());
        assertThat(collegeA).isEqualTo(6);
        assertThat(nameA).isNotBlank();
    }

    // ------------------------------------------------------------------ who may open what

    @Test
    void everyRoleOpensItsOwnDashboardAndNoOtherRolesDashboard() throws Exception {
        record Who(String token, String own) {}
        List<Who> everyone = List.of(new Who(adminToken, "platform"), new Who(a.admin().token(), "college"), new Who(tA1.token(), "teacher"),
                new Who(c1.token(), "creator"), new Who(sA1.token(), "student"), new Who(u1.token(), "student"));
        for (Who who : everyone) {
            for (String type : List.of("platform", "college", "teacher", "creator", "student")) {
                boolean allowed = type.equals(who.own()) || type.equals("student");
                JsonNode res = get(who.token(), "/api/dashboards/" + type + "?refresh=true", allowed ? 200 : 403);
                if (!allowed) assertThat(code(res)).as("%s opening %s", who.own(), type).isEqualTo("DASHBOARD_NOT_ALLOWED");
            }
            List<String> offered = new ArrayList<>();
            get(who.token(), "/api/dashboards", 200).forEach(x -> offered.add(x.get("type").asText()));
            assertThat(offered).contains(who.own());
            if (!who.own().equals("student")) assertThat(offered).containsExactly(who.own(), "student");
        }
        get(null, "/api/dashboards/platform", 401);
        get(null, "/api/dashboards", 401);
        assertThat(code(get(adminToken, "/api/dashboards/nothing", 400))).isEqualTo("VALIDATION_FAILED");
        get(adminToken, "/api/dashboards/platform?days=0", 400);
        get(adminToken, "/api/dashboards/platform?days=366", 400);
        assertThat(get(adminToken, "/api/dashboards/platform?days=365&refresh=true", 200).get("days").asInt()).isEqualTo(365);
        assertThat(get(adminToken, "/api/dashboards/platform?days=7&refresh=true", 200).get("series").get(0).get("points")).hasSize(7);
    }

    // ------------------------------------------------------------------ cache and refresh

    @Test
    void numbersAreKeptForAFewMinutesUntilTheyAreRefreshed() throws Exception {
        College own = newCollege();
        String admin = own.admin().token();
        JsonNode first = get(admin, "/api/dashboards/college", 200);
        assertThat(first.get("cached").asBoolean()).isFalse();
        assertThat(metric(first, "teachers").asLong()).isZero();

        member(own, "TEACHER");
        JsonNode again = get(admin, "/api/dashboards/college", 200);
        assertThat(again.get("cached").asBoolean()).isTrue();
        assertThat(again.get("updatedAt").asText()).isEqualTo(first.get("updatedAt").asText());
        assertThat(metric(again, "teachers").asLong()).as("still the kept numbers").isZero();

        JsonNode otherPeriod = get(admin, "/api/dashboards/college?days=7", 200);
        assertThat(otherPeriod.get("cached").asBoolean()).as("another period is another cache entry").isFalse();
        assertThat(metric(otherPeriod, "teachers").asLong()).isEqualTo(1);

        JsonNode fresh = get(admin, "/api/dashboards/college?refresh=true", 200);
        assertThat(fresh.get("cached").asBoolean()).isFalse();
        assertThat(metric(fresh, "teachers").asLong()).isEqualTo(1);
        JsonNode kept = get(admin, "/api/dashboards/college", 200);
        assertThat(kept.get("cached").asBoolean()).isTrue();
        assertThat(metric(kept, "teachers").asLong()).isEqualTo(1);
        assertThat(kept.get("updatedAt").asText()).isEqualTo(fresh.get("updatedAt").asText());
    }

    @Test
    void theKeptNumbersOfOnePersonAreNeverShownToAnother() throws Exception {
        JsonNode mine = get(a.admin().token(), "/api/dashboards/college", 200);
        JsonNode theirs = get(b.admin().token(), "/api/dashboards/college", 200);
        assertThat(metric(mine, "students").asLong()).isEqualTo(3);
        assertThat(metric(theirs, "students").asLong()).isEqualTo(1);
        assertThat(get(a.admin().token(), "/api/dashboards/college", 200).get("cached").asBoolean()).isTrue();
        assertThat(metric(get(a.admin().token(), "/api/dashboards/college", 200), "students").asLong()).isEqualTo(3);
        // the two teachers of one college have the same type and organisation but different departments and people
        JsonNode t1 = get(tA1.token(), "/api/dashboards/teacher", 200);
        JsonNode t2 = get(tA2.token(), "/api/dashboards/teacher", 200);
        assertThat(metric(t1, "attempts").asLong()).isEqualTo(5);
        assertThat(metric(t2, "attempts").asLong()).isEqualTo(1);
        // the student dashboard of two people of one college
        assertThat(metric(get(sA1.token(), "/api/dashboards/student", 200), "attempts").asLong()).isEqualTo(2);
        assertThat(metric(get(sA2.token(), "/api/dashboards/student", 200), "attempts").asLong()).isEqualTo(1);
    }

    @Test
    void refreshingIsLimitedPerPerson() throws Exception {
        College own = newCollege();
        String admin = own.admin().token();
        for (int i = 0; i < 12; i++) get(admin, "/api/dashboards/college?refresh=true", 200);
        assertThat(code(get(admin, "/api/dashboards/college?refresh=true", 429))).isEqualTo("RATE_LIMITED");
        assertThat(get(admin, "/api/dashboards/college", 200).get("cached").asBoolean()).as("reading the kept numbers is never limited").isTrue();
        // another person is not affected
        get(b.admin().token(), "/api/dashboards/college?refresh=true", 200);
    }
}
