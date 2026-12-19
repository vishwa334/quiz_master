package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 13, the part that must never fail: who sees which rows of every report. One world (two colleges, two creators, a plain user), every report
 * read to the end by every kind of caller, and the exact set of people, quizzes, departments, sales or items each of them may see. Also filters,
 * cursor paging and every report running for the platform admin.
 */
class ReportsTenantIntegrationTest extends ReportsTestBase {

    @BeforeAll
    void world() throws Exception {
        buildWorld();
    }

    // ------------------------------------------------------------------ results

    @Test
    void resultsShowEachCallerOnlyTheirOwnScope() throws Exception {
        Rep admin = read(adminToken, "results", "");
        assertThat(admin.set("username")).contains(sA1.username(), sA2.username(), sA3.username(), sB.username(), u1.username());
        assertThat(admin.pages()).as("cursor paging in pages of 3").isGreaterThan(1);

        Rep ca = read(a.admin().token(), "results", "");
        assertThat(ca.set("username")).containsExactlyInAnyOrder(sA1.username(), sA2.username(), sA3.username());
        assertThat(ca.size()).isEqualTo(6);
        assertThat(ca.set("college")).hasSize(1);
        assertThat(ca.set("quiz")).containsExactlyInAnyOrder(quizA, quizT, quizR);

        Rep ta1 = read(tA1.token(), "results", "");
        assertThat(ta1.set("username")).containsExactlyInAnyOrder(sA1.username(), sA3.username());
        assertThat(ta1.size()).isEqualTo(5);
        Rep ta2 = read(tA2.token(), "results", "");
        assertThat(ta2.set("username")).containsExactly(sA2.username());
        assertThat(ta2.size()).isEqualTo(1);

        assertThat(read(b.admin().token(), "results", "").set("username")).containsExactly(sB.username());
        assertThat(read(tB.token(), "results", "").set("username")).containsExactly(sB.username());

        // a student: only their own published results, whatever they ask for
        Rep s1 = read(sA1.token(), "results", "");
        assertThat(s1.set("username")).containsExactly(sA1.username());
        assertThat(s1.size()).isEqualTo(2);
        assertThat(read(sA1.token(), "results", "studentId=" + sA2.id()).set("username")).containsExactly(sA1.username());
        assertThat(read(sA1.token(), "results", "status=SUBMITTED").set("username")).as("a student cannot widen the status").containsExactly(sA1.username());
        assertThat(read(sB.token(), "results", "").set("username")).containsExactly(sB.username());
        assertThat(read(u1.token(), "results", "").set("username")).as("a person with no college sees their own").containsExactly(u1.username());

        // a creator: the attempts on the quizzes of their own workspace
        assertThat(read(c1.token(), "results", "").set("username")).containsExactly(u1.username());
        assertThat(read(c2.token(), "results", "").size()).isZero();
    }

    @Test
    void filtersOnlyNarrowAndNeverWidenTheScope() throws Exception {
        String adminA = a.admin().token();
        // another college's filter is refused for college people, accepted (and exact) for the platform admin
        assertThat(code(refused(adminA, "results", "organisationId=" + b.id(), 403))).isEqualTo("FILTER_NOT_ALLOWED");
        assertThat(code(refused(tA1.token(), "results", "organisationId=" + b.id(), 403))).isEqualTo("FILTER_NOT_ALLOWED");
        assertThat(code(refused(c1.token(), "results", "organisationId=" + b.id(), 403))).isEqualTo("FILTER_NOT_ALLOWED");
        assertThat(read(adminA, "results", "organisationId=" + a.id()).size()).isEqualTo(6);
        assertThat(read(adminToken, "results", "organisationId=" + b.id()).set("username")).containsExactly(sB.username());
        assertThat(read(adminToken, "results", "organisationId=" + a.id()).size()).isEqualTo(6);

        // a student or department of another college gives nothing
        assertThat(read(adminA, "results", "studentId=" + sB.id()).size()).isZero();
        assertThat(read(adminA, "results", "departmentId=" + dB).size()).isZero();
        assertThat(read(adminA, "results", "quizId=" + quizBId).size()).isZero();
        assertThat(read(tA1.token(), "results", "departmentId=" + dA2).size()).as("a teacher cannot reach another department").isZero();
        assertThat(read(tA1.token(), "results", "studentId=" + sA2.id()).size()).isZero();

        // the filters themselves
        assertThat(read(adminA, "results", "departmentId=" + dA2).set("username")).containsExactly(sA2.username());
        assertThat(read(adminA, "results", "departmentId=" + dA1).set("username")).containsExactlyInAnyOrder(sA1.username(), sA3.username());
        assertThat(read(adminA, "results", "teacherId=" + tA1.id()).set("username")).containsExactly(sA1.username());
        assertThat(read(adminA, "results", "quizId=" + quizRId).size()).isEqualTo(3);
        assertThat(read(adminA, "results", "studentId=" + sA1.id()).size()).isEqualTo(2);
        assertThat(read(adminA, "results", "status=PUBLISHED").size()).isEqualTo(6);
        assertThat(read(adminA, "results", "status=SUBMITTED").size()).isZero();
        assertThat(read(adminA, "results", "categoryId=999999999").size()).isZero();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        assertThat(read(adminA, "results", "from=" + today + "&to=" + today).size()).as("both ends of the range count").isEqualTo(6);
        assertThat(read(adminA, "results", "from=" + today.plusDays(1)).size()).isZero();
        assertThat(read(adminA, "results", "to=" + today.minusDays(1)).size()).isZero();

        // wrong values are refused, not ignored
        assertThat(code(refused(adminA, "results", "status=BOGUS", 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(refused(adminA, "results", "from=" + today + "&to=" + today.minusDays(2), 400))).isEqualTo("VALIDATION_FAILED");
        refused(adminA, "results", "from=2026-13-45", 400);
        refused(adminA, "results", "limit=0", 400);
        refused(adminA, "results", "limit=101", 400);
        get(adminA, "/api/reports/no-such-report", 404);
        get(null, "/api/reports/results", 401);
    }

    @Test
    void cursorPagingVisitsEveryRowOnceInOrder() throws Exception {
        Rep one = read(a.admin().token(), "results", "", 1);
        Rep big = read(a.admin().token(), "results", "", 100);
        assertThat(one.pages()).isEqualTo(6);
        assertThat(big.pages()).isEqualTo(1);
        assertThat(one.rows()).isEqualTo(big.rows());
        JsonNode last = get(a.admin().token(), "/api/reports/results?limit=6", 200);
        assertThat(last.get("nextCursor").isNull()).as("exactly a full page ends the list").isTrue();
        JsonNode page1 = get(a.admin().token(), "/api/reports/results?limit=5", 200);
        assertThat(page1.get("nextCursor").isNull()).isFalse();
        JsonNode page2 = get(a.admin().token(), "/api/reports/results?limit=5&cursor=" + page1.get("nextCursor").asText(), 200);
        assertThat(page2.get("rows")).hasSize(1);
        assertThat(page2.get("nextCursor").isNull()).isTrue();
    }

    @Test
    void aStudentSeesTheGradeOnlyWhenTheQuizShowsGrades() throws Exception {
        College own = newCollege();
        long d = dept(own, "Grades");
        Member student = member(own, "STUDENT", d);
        long hidden = quiz(own.admin().token(), List.of(d), java.util.Map.of("showGrades", false));
        take(student.token(), hidden, 2);
        Rep asStudent = read(student.token(), "results", "");
        assertThat(asStudent.size()).isEqualTo(1);
        assertThat(asStudent.cell(asStudent.rows().get(0), "grade")).as("the grade is hidden from the student").isNull();
        assertThat(asStudent.cell(asStudent.rows().get(0), "percentage")).isEqualTo("100.00");
        Rep staff = read(own.admin().token(), "results", "");
        assertThat(staff.cell(staff.rows().get(0), "grade")).isNotBlank();
        assertThat(staff.cell(staff.rows().get(0), "student")).isNotBlank();
    }

    // ------------------------------------------------------------------ grouped results

    @Test
    void resultsByQuizAreScopedAndTheNumbersAreRight() throws Exception {
        Rep ca = read(a.admin().token(), "results-by-quiz", "");
        assertThat(ca.set("quiz")).containsExactlyInAnyOrder(quizA, quizT, quizR);
        JsonNode qa = ca.row("quiz", quizA);
        assertThat(ca.cell(qa, "attempts")).isEqualTo("2");
        assertThat(ca.cell(qa, "students")).isEqualTo("2");
        assertThat(ca.cell(qa, "average")).isEqualTo("75.00");
        assertThat(ca.cell(qa, "highest")).isEqualTo("100.00");
        assertThat(ca.cell(qa, "lowest")).isEqualTo("50.00");
        assertThat(ca.cell(qa, "passRate")).isEqualTo("50.00");
        assertThat(ca.cell(ca.row("quiz", quizR), "attempts")).isEqualTo("3");
        assertThat(ca.cell(ca.row("quiz", quizR), "passRate")).isEqualTo("0.00");

        assertThat(read(tA1.token(), "results-by-quiz", "").set("quiz")).containsExactlyInAnyOrder(quizA, quizT, quizR);
        Rep t2 = read(tA2.token(), "results-by-quiz", "");
        assertThat(t2.set("quiz")).containsExactly(quizA);
        assertThat(t2.cell(t2.rows().get(0), "attempts")).as("a teacher counts only the students of their departments").isEqualTo("1");
        assertThat(read(b.admin().token(), "results-by-quiz", "").set("quiz")).containsExactly(quizB);
        assertThat(read(c1.token(), "results-by-quiz", "").set("quiz")).containsExactly(quizC1Title);
        assertThat(read(c2.token(), "results-by-quiz", "").size()).isZero();
        assertThat(read(adminToken, "results-by-quiz", "").set("quiz")).contains(quizA, quizT, quizR, quizB, quizC1Title);

        assertThat(code(refused(sA1.token(), "results-by-quiz", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
        assertThat(code(refused(u1.token(), "results-by-quiz", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
    }

    @Test
    void resultsByDepartmentAndTeacherAreScoped() throws Exception {
        String nameA1 = jdbc.queryForObject("select name from department where id = ?", String.class, dA1);
        String nameA2 = jdbc.queryForObject("select name from department where id = ?", String.class, dA2);
        String nameB = jdbc.queryForObject("select name from department where id = ?", String.class, dB);

        Rep ca = read(a.admin().token(), "results-by-department", "");
        assertThat(ca.set("department")).containsExactlyInAnyOrder(nameA1, nameA2);
        JsonNode d1 = ca.row("department", nameA1);
        assertThat(ca.cell(d1, "students")).isEqualTo("2");
        assertThat(ca.cell(d1, "attempts")).isEqualTo("5");
        assertThat(ca.cell(d1, "average")).isEqualTo("40.00");
        assertThat(ca.cell(d1, "passRate")).isEqualTo("40.00");
        assertThat(ca.cell(ca.row("department", nameA2), "attempts")).isEqualTo("1");

        assertThat(read(tA1.token(), "results-by-department", "").set("department")).containsExactly(nameA1);
        assertThat(read(tA2.token(), "results-by-department", "").set("department")).containsExactly(nameA2);
        assertThat(read(b.admin().token(), "results-by-department", "").set("department")).containsExactly(nameB);
        assertThat(read(adminToken, "results-by-department", "").set("department")).contains(nameA1, nameA2, nameB);
        assertThat(read(tA1.token(), "results-by-department", "departmentId=" + dA2).size()).isZero();
        for (String token : new String[]{sA1.token(), c1.token(), u1.token()}) {
            assertThat(code(refused(token, "results-by-department", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
        }

        // by teacher: the college admin sees every author of the college, a teacher only their own quizzes
        String college = jdbc.queryForObject("select name from organisation where id = ?", String.class, a.id());
        Rep byTeacher = read(a.admin().token(), "results-by-teacher", "");
        assertThat(byTeacher.size()).isEqualTo(2);
        assertThat(byTeacher.set("college")).containsExactly(college);
        assertThat(byTeacher.col("attempts")).containsExactlyInAnyOrder("5", "1");
        Rep own = read(tA1.token(), "results-by-teacher", "");
        assertThat(own.size()).isEqualTo(1);
        assertThat(own.cell(own.rows().get(0), "quizzes")).isEqualTo("1");
        assertThat(own.cell(own.rows().get(0), "attempts")).isEqualTo("1");
        assertThat(read(tA2.token(), "results-by-teacher", "").size()).isZero();
        assertThat(read(b.admin().token(), "results-by-teacher", "").size()).isEqualTo(1);
        for (String token : new String[]{sA1.token(), c1.token(), u1.token()}) {
            assertThat(code(refused(token, "results-by-teacher", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
        }
    }

    @Test
    void studentHistoryIsOneRowPerStudentWithinTheScope() throws Exception {
        Rep ca = read(a.admin().token(), "student-history", "");
        assertThat(ca.set("username")).containsExactlyInAnyOrder(sA1.username(), sA2.username(), sA3.username());
        JsonNode h = ca.row("username", sA1.username());
        assertThat(ca.cell(h, "quizzes")).isEqualTo("2");
        assertThat(ca.cell(h, "attempts")).isEqualTo("2");
        assertThat(ca.cell(h, "average")).isEqualTo("100.00");
        assertThat(ca.cell(h, "best")).isEqualTo("100.00");
        assertThat(ca.cell(h, "latest")).isEqualTo("100.00");
        assertThat(ca.cell(h, "passRate")).isEqualTo("100.00");
        assertThat(ca.cell(h, "lastAttempt")).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(ca.cell(ca.row("username", sA3.username()), "attempts")).isEqualTo("3");

        assertThat(read(tA1.token(), "student-history", "").set("username")).containsExactlyInAnyOrder(sA1.username(), sA3.username());
        assertThat(read(tA2.token(), "student-history", "").set("username")).containsExactly(sA2.username());
        assertThat(read(b.admin().token(), "student-history", "").set("username")).containsExactly(sB.username());
        assertThat(read(sA1.token(), "student-history", "").set("username")).containsExactly(sA1.username());
        assertThat(read(sA1.token(), "student-history", "studentId=" + sA2.id()).set("username")).containsExactly(sA1.username());
        assertThat(read(u1.token(), "student-history", "").set("username")).containsExactly(u1.username());
        assertThat(read(c1.token(), "student-history", "").set("username")).containsExactly(u1.username());
        assertThat(read(c2.token(), "student-history", "").size()).isZero();
        assertThat(read(tA1.token(), "student-history", "departmentId=" + dA2).size()).isZero();
        assertThat(read(adminToken, "student-history", "").set("username")).contains(sA1.username(), sB.username(), u1.username());
    }

    @Test
    void attemptIntegrityIsScopedLikeResultsAndHiddenFromStudents() throws Exception {
        assertThat(read(a.admin().token(), "attempts-integrity", "").size()).isEqualTo(6);
        assertThat(read(tA1.token(), "attempts-integrity", "").size()).isEqualTo(5);
        assertThat(read(tA2.token(), "attempts-integrity", "").size()).isEqualTo(1);
        assertThat(read(b.admin().token(), "attempts-integrity", "").size()).isEqualTo(1);
        assertThat(read(c1.token(), "attempts-integrity", "").size()).isEqualTo(1);
        assertThat(read(c2.token(), "attempts-integrity", "").size()).isZero();
        String college = jdbc.queryForObject("select name from organisation where id = ?", String.class, a.id());
        assertThat(read(a.admin().token(), "attempts-integrity", "").set("college")).containsExactly(college);
        assertThat(code(refused(sA1.token(), "attempts-integrity", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
        assertThat(code(refused(u1.token(), "attempts-integrity", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");

        // an event recorded during an attempt shows in its row
        long attempt = jdbc.queryForObject("select id from quiz_attempt where user_id = ? and quiz_id = ? order by id limit 1", Long.class, sB.id(), quizBId);
        jdbc.update("insert into attempt_event (attempt_id, type, occurred_at) values (?, 'TAB_HIDDEN', now()), (?, 'TAB_HIDDEN', now()), (?, 'FULLSCREEN_EXIT', now())", attempt, attempt, attempt);
        Rep b1 = read(b.admin().token(), "attempts-integrity", "");
        assertThat(b1.cell(b1.rows().get(0), "tabSwitches")).isEqualTo("2");
        assertThat(b1.cell(b1.rows().get(0), "fullscreenExits")).isEqualTo("1");
    }

    // ------------------------------------------------------------------ money

    @Test
    void paymentsAndEarningsAreScopedToTheSellerAndTheBuyer() throws Exception {
        Rep seller = read(c2.token(), "payments", "");
        assertThat(seller.set("reference")).containsExactlyInAnyOrder(demoRef, realRef);
        JsonNode real = seller.row("reference", realRef);
        assertThat(seller.cell(real, "amount")).isEqualTo("100.00");
        assertThat(seller.cell(real, "commission")).isEqualTo("20.00");
        assertThat(seller.cell(real, "sellerAmount")).isEqualTo("80.00");
        assertThat(seller.cell(real, "gateway")).isEqualTo("STRIPE");
        assertThat(seller.cell(real, "buyer")).as("a creator sees the buyer's first name only").isEqualTo("Buy");
        assertThat(read(c2.token(), "payments", "gateway=STRIPE").set("reference")).containsExactly(realRef);
        assertThat(read(c2.token(), "payments", "gateway=DEMO").set("reference")).containsExactly(demoRef);
        assertThat(read(c2.token(), "payments", "status=REFUNDED").size()).isZero();
        assertThat(read(c2.token(), "payments", "quizId=" + quizC2).size()).isEqualTo(2);
        assertThat(read(c2.token(), "payments", "quizId=" + quizC1).size()).isZero();
        assertThat(code(refused(c2.token(), "payments", "gateway=PAYPAL", 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(read(c1.token(), "payments", "").size()).as("another creator sees nothing of it").isZero();

        // a buyer sees their own purchases only (a student filter cannot widen that)
        assertThat(read(buyerDemo.token(), "payments", "").set("reference")).containsExactly(demoRef);
        assertThat(read(buyerReal.token(), "payments", "").set("reference")).containsExactly(realRef);
        assertThat(read(buyerReal.token(), "payments", "studentId=" + buyerDemo.id()).set("reference")).containsExactly(realRef);
        assertThat(read(u1.token(), "payments", "").size()).isZero();

        Rep admin = read(adminToken, "payments", "");
        assertThat(admin.set("reference")).contains(demoRef, realRef);
        assertThat(admin.cell(admin.row("reference", realRef), "buyer")).isEqualTo("Buy Er");

        // earnings: the creator's own, never a college person's or a buyer's
        Rep earnings = read(c2.token(), "earnings", "");
        assertThat(earnings.size()).isEqualTo(2);
        JsonNode e = earnings.row("reference", realRef);
        assertThat(earnings.cell(e, "gross")).isEqualTo("100.00");
        assertThat(earnings.cell(e, "commission")).isEqualTo("20.00");
        assertThat(earnings.cell(e, "net")).isEqualTo("80.00");
        assertThat(earnings.cell(e, "status")).isEqualTo("HELD");
        assertThat(read(c2.token(), "earnings", "gateway=DEMO").set("reference")).containsExactly(demoRef);
        assertThat(read(c1.token(), "earnings", "").size()).isZero();
        assertThat(read(adminToken, "earnings", "").set("reference")).contains(demoRef, realRef);

        for (String token : new String[]{a.admin().token(), tA1.token()}) {
            assertThat(code(refused(token, "payments", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
            assertThat(code(refused(token, "earnings", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
        }
        assertThat(code(refused(buyerDemo.token(), "earnings", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
        assertThat(code(refused(sA1.token(), "earnings", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
    }

    // ------------------------------------------------------------------ learning, users, emails

    @Test
    void learningContentIsScopedToTheCollegeTheAuthorAndTheWorkspace() throws Exception {
        assertThat(read(a.admin().token(), "learning-content", "").set("title")).containsExactlyInAnyOrder(itemA, itemT);
        assertThat(read(tA1.token(), "learning-content", "").set("title")).as("a teacher sees what they wrote").containsExactly(itemT);
        assertThat(read(tA2.token(), "learning-content", "").size()).isZero();
        assertThat(read(b.admin().token(), "learning-content", "").set("title")).containsExactly(itemB);
        assertThat(read(c1.token(), "learning-content", "").set("title")).containsExactly(itemC1);
        assertThat(read(c2.token(), "learning-content", "").size()).isZero();
        assertThat(read(adminToken, "learning-content", "").set("title")).contains(itemA, itemT, itemB, itemC1);
        assertThat(read(adminToken, "learning-content", "organisationId=" + b.id()).set("title")).containsExactly(itemB);
        assertThat(read(a.admin().token(), "learning-content", "departmentId=" + dA1).set("title")).containsExactly(itemT);
        assertThat(read(a.admin().token(), "learning-content", "status=PUBLISHED").size()).isZero();
        assertThat(read(a.admin().token(), "learning-content", "status=DRAFT").size()).isEqualTo(2);
        assertThat(code(refused(a.admin().token(), "learning-content", "organisationId=" + b.id(), 403))).isEqualTo("FILTER_NOT_ALLOWED");
        assertThat(code(refused(sA1.token(), "learning-content", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
    }

    @Test
    void usersAndEmailsAreForThePlatformAdminOnly() throws Exception {
        JsonNode firstPage = get(adminToken, "/api/reports/users?limit=5", 200);
        assertThat(firstPage.get("rows")).hasSize(5);
        Rep one = read(adminToken, "users", "organisationId=" + a.id(), 100);
        assertThat(one.col("username")).contains(sA1.username(), tA1.username()).doesNotContain(sB.username());
        assertThat(one.cell(one.row("username", sA1.username()), "memberships")).contains("(STUDENT)");
        assertThat(one.cell(one.row("username", sA1.username()), "roles")).isEqualTo("USER");
        assertThat(one.cell(one.row("username", sA1.username()), "verified")).isNotBlank();
        assertThat(read(adminToken, "users", "organisationId=" + a.id() + "&status=SUSPENDED", 100).size()).isZero();
        assertThat(get(adminToken, "/api/reports/emails?limit=5", 200).get("rows").size()).isGreaterThan(0);
        for (String token : new String[]{a.admin().token(), tA1.token(), sA1.token(), c1.token(), u1.token()}) {
            assertThat(code(refused(token, "users", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
            assertThat(code(refused(token, "emails", "", 403))).isEqualTo("REPORT_NOT_ALLOWED");
        }
    }

    // ------------------------------------------------------------------ catalog and the platform admin

    @Test
    void theCatalogListsOnlyTheReportsOfTheCallersRole() throws Exception {
        assertThat(keysOf(adminToken)).containsExactly("results", "results-by-quiz", "results-by-department", "results-by-teacher", "student-history",
                "attempts-integrity", "payments", "earnings", "learning-content", "users", "emails");
        assertThat(keysOf(a.admin().token())).containsExactly("results", "results-by-quiz", "results-by-department", "results-by-teacher", "student-history",
                "attempts-integrity", "learning-content");
        assertThat(keysOf(tA1.token())).containsExactly("results", "results-by-quiz", "results-by-department", "results-by-teacher", "student-history",
                "attempts-integrity", "learning-content");
        assertThat(keysOf(c1.token())).containsExactly("results", "results-by-quiz", "student-history", "attempts-integrity", "payments", "earnings", "learning-content");
        assertThat(keysOf(sA1.token())).containsExactly("results", "student-history", "payments");
        assertThat(keysOf(u1.token())).containsExactly("results", "student-history", "payments");
        get(null, "/api/reports", 401);

        JsonNode entry = get(a.admin().token(), "/api/reports", 200).get(0);
        assertThat(entry.get("columns").size()).isGreaterThan(5);
        assertThat(entry.get("filters").toString()).contains("departmentId").contains("teacherId");
        assertThat(entry.get("statuses").toString()).contains("PUBLISHED");
    }

    List<String> keysOf(String token) throws Exception {
        List<String> keys = new java.util.ArrayList<>();
        get(token, "/api/reports", 200).forEach(e -> keys.add(e.get("key").asText()));
        return keys;
    }

    @Test
    void everyReportRunsForThePlatformAdminWithEveryFilterAtOnce() throws Exception {
        for (String key : keysOf(adminToken)) {
            JsonNode page = get(adminToken, "/api/reports/" + key + "?limit=5", 200);
            assertThat(page.get("columns").size()).as(key).isGreaterThan(2);
            page.get("rows").forEach(r -> assertThat(r.size()).as(key).isEqualTo(page.get("columns").size()));
            // all filters together must still be valid SQL for the report (they only narrow, so an empty page is fine)
            get(adminToken, "/api/reports/" + key + "?limit=5&from=2020-01-01&to=2099-12-31&organisationId=" + a.id() + "&departmentId=" + dA1 + "&teacherId=" + tA1.id()
                    + "&quizId=" + quizAId + "&categoryId=1&studentId=" + sA1.id() + "&gateway=STRIPE", 200);
        }
        Set<String> filtersOfResults = Set.of();
        assertThat(filtersOfResults).isEmpty();
    }
}
