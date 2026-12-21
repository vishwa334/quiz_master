package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 14c, the pick lists of the report filters: GET /api/reports/lookups/{organisations|departments|teachers|quizzes|students}. Same world as the
 * reports tenant tests (two colleges, two creators, a plain user); every list is read as every kind of caller and must show exactly the scope of that
 * caller's reports: a college admin never sees the other college, a teacher only their own departments, a creator only their own quizzes, a student
 * only themselves.
 */
class ReportLookupsIntegrationTest extends ReportsTestBase {

    @BeforeAll
    void world() throws Exception {
        buildWorld();
    }

    private static final String BASE = "/api/reports/lookups/";

    /** "q=Mem Ber&limit=2" with every value percent-encoded. */
    private static String enc(String qs) {
        if (qs == null || qs.isEmpty()) return "";
        List<String> parts = new ArrayList<>();
        for (String pair : qs.split("&")) {
            int eq = pair.indexOf('=');
            parts.add(eq < 0 ? pair : pair.substring(0, eq + 1) + java.net.URLEncoder.encode(pair.substring(eq + 1), java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return "?" + String.join("&", parts);
    }

    private JsonNode lookup(String token, String kind, String qs) throws Exception {
        return get(token, BASE + kind + enc(qs), 200);
    }

    private List<Long> ids(JsonNode page) {
        List<Long> out = new ArrayList<>();
        page.get("items").forEach(i -> out.add(i.get("id").asLong()));
        return out;
    }

    private List<String> labels(JsonNode page) {
        List<String> out = new ArrayList<>();
        page.get("items").forEach(i -> out.add(i.get("label").asText()));
        return out;
    }

    private List<Long> readAll(String token, String kind, String qs) throws Exception {
        List<Long> out = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            JsonNode page = lookup(token, kind, "limit=2" + (qs.isEmpty() ? "" : "&" + qs) + (cursor == null ? "" : "&cursor=" + cursor));
            assertThat(page.get("items").size()).isLessThanOrEqualTo(2);
            out.addAll(ids(page));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asText();
            assertThat(++pages).as("paging must end").isLessThan(500);
        } while (cursor != null);
        return out;
    }

    private String code(String token, String kind, String qs, int status) throws Exception {
        return code(get(token, BASE + kind + enc(qs), status));
    }

    // ------------------------------------------------------------------ organisations

    @Test
    void organisationsAreTheCallersOwnScope() throws Exception {
        assertThat(ids(lookup(adminToken, "organisations", "q=Learn College&limit=20"))).contains(a.id(), b.id());
        assertThat(ids(lookup(adminToken, "organisations", "limit=20"))).as("newest first").contains(a.id(), b.id(), c1.orgId(), c2.orgId());
        assertThat(readAll(a.admin().token(), "organisations", "")).containsExactly(a.id());
        assertThat(readAll(tA1.token(), "organisations", "")).containsExactly(a.id());
        assertThat(readAll(b.admin().token(), "organisations", "")).containsExactly(b.id());
        assertThat(readAll(c1.token(), "organisations", "")).containsExactly(c1.orgId());
        assertThat(readAll(sA1.token(), "organisations", "")).as("a student: where their published results are").containsExactly(a.id());
        assertThat(readAll(u1.token(), "organisations", "")).containsExactly(c1.orgId());
        // a search is a plain text search: % and _ are letters, not wildcards
        assertThat(ids(lookup(adminToken, "organisations", "q=%"))).isEmpty();
        String firstWord = jdbc.queryForObject("select name from organisation where id = ?", String.class, a.id());
        assertThat(ids(lookup(adminToken, "organisations", "q=" + firstWord.toLowerCase()))).contains(a.id());
        assertThat(ids(lookup(b.admin().token(), "organisations", "q=" + firstWord))).as("the other college is not found by name").isEmpty();
    }

    // ------------------------------------------------------------------ departments

    @Test
    void departmentsAreOnlyThoseTheCallerMayFilterBy() throws Exception {
        assertThat(readAll(adminToken, "departments", "organisationId=" + a.id())).containsExactlyInAnyOrder(dA1, dA2);
        assertThat(readAll(adminToken, "departments", "organisationId=" + b.id())).containsExactly(dB);
        assertThat(readAll(a.admin().token(), "departments", "")).containsExactlyInAnyOrder(dA1, dA2).doesNotContain(dB);
        assertThat(readAll(b.admin().token(), "departments", "")).containsExactly(dB);
        assertThat(readAll(tA1.token(), "departments", "")).as("a teacher: only their own departments").containsExactly(dA1);
        assertThat(readAll(tA2.token(), "departments", "")).containsExactly(dA2);
        assertThat(readAll(tB.token(), "departments", "")).containsExactly(dB);
        assertThat(readAll(c1.token(), "departments", "")).as("a creator workspace has no departments").isEmpty();

        // the other college cannot even be named
        assertThat(code(a.admin().token(), "departments", "organisationId=" + b.id(), 403)).isEqualTo("FILTER_NOT_ALLOWED");
        assertThat(code(tA1.token(), "departments", "organisationId=" + b.id(), 403)).isEqualTo("FILTER_NOT_ALLOWED");
        assertThat(code(c1.token(), "departments", "organisationId=" + a.id(), 403)).isEqualTo("FILTER_NOT_ALLOWED");

        // a student (and a person with no college) has no department filter
        assertThat(code(sA1.token(), "departments", "", 403)).isEqualTo("LOOKUP_NOT_ALLOWED");
        assertThat(code(u1.token(), "departments", "", 403)).isEqualTo("LOOKUP_NOT_ALLOWED");
        get(null, BASE + "departments", 401);

        // search by name, whatever the case
        String name = jdbc.queryForObject("select name from department where id = ?", String.class, dA1);
        assertThat(readAll(a.admin().token(), "departments", "q=" + name.toUpperCase())).containsExactly(dA1);
        assertThat(readAll(a.admin().token(), "departments", "q=no-such-department")).isEmpty();
    }

    // ------------------------------------------------------------------ teachers

    @Test
    void teachersAreTheQuizAuthorsInTheCallersScopeAndNeedTwoCharacters() throws Exception {
        assertThat(code(a.admin().token(), "teachers", "", 400)).isEqualTo("VALIDATION_FAILED");
        assertThat(code(a.admin().token(), "teachers", "q=t", 400)).isEqualTo("VALIDATION_FAILED");
        assertThat(code(a.admin().token(), "teachers", "q=  t ", 400)).isEqualTo("VALIDATION_FAILED");

        assertThat(readAll(a.admin().token(), "teachers", "q=" + tA1.username())).containsExactly(tA1.id());
        assertThat(readAll(a.admin().token(), "teachers", "q=" + a.admin().username())).as("the college admin wrote quizzes too").containsExactly(a.admin().id());
        assertThat(readAll(a.admin().token(), "teachers", "q=" + tA2.username())).as("a teacher who wrote no quiz has nothing to report on").isEmpty();
        assertThat(readAll(a.admin().token(), "teachers", "q=" + tB.username())).as("never the other college").isEmpty();
        assertThat(readAll(a.admin().token(), "teachers", "q=" + b.admin().username())).isEmpty();
        assertThat(readAll(tA1.token(), "teachers", "q=" + tA1.username())).containsExactly(tA1.id());
        assertThat(readAll(tA1.token(), "teachers", "q=" + tB.username())).isEmpty();
        assertThat(readAll(adminToken, "teachers", "q=" + b.admin().username())).containsExactly(b.admin().id());
        assertThat(readAll(adminToken, "teachers", "q=" + tA1.username() + "&organisationId=" + b.id())).as("narrowed to another college").isEmpty();
        assertThat(readAll(c1.token(), "teachers", "q=" + jdbc.queryForObject("select username from users where user_id = ?", String.class, c1.userId())))
                .containsExactly(c1.userId());
        assertThat(readAll(c1.token(), "teachers", "q=" + tA1.username())).isEmpty();
        assertThat(code(a.admin().token(), "teachers", "q=" + tA1.username() + "&organisationId=" + b.id(), 403)).isEqualTo("FILTER_NOT_ALLOWED");
        assertThat(code(sA1.token(), "teachers", "q=" + tA1.username(), 403)).isEqualTo("LOOKUP_NOT_ALLOWED");
        assertThat(labels(lookup(a.admin().token(), "teachers", "q=" + tA1.username()))).containsExactly("Mem Ber");
    }

    // ------------------------------------------------------------------ quizzes

    @Test
    void quizzesAreOnlyTheOnesTheCallerMayReportOn() throws Exception {
        long draft = post(a.admin().token(), "/api/org/quizzes", Map.of("title", "Draft only " + uniq("dr"), "description", "x", "durationMinutes", 10), 200).get("id").asLong();

        assertThat(readAll(adminToken, "quizzes", "organisationId=" + a.id())).contains(quizAId, quizTId, quizRId).doesNotContain(quizBId, draft);
        assertThat(readAll(a.admin().token(), "quizzes", "")).containsExactlyInAnyOrder(quizAId, quizTId, quizRId);
        assertThat(readAll(b.admin().token(), "quizzes", "")).containsExactly(quizBId);
        assertThat(readAll(tA1.token(), "quizzes", "")).as("a teacher: written by them or assigned to their department").containsExactlyInAnyOrder(quizAId, quizTId, quizRId);
        assertThat(readAll(tA2.token(), "quizzes", "")).containsExactly(quizAId);
        assertThat(readAll(tB.token(), "quizzes", "")).containsExactly(quizBId);
        assertThat(readAll(c1.token(), "quizzes", "")).as("a creator: only their own quizzes").containsExactly(quizC1);
        assertThat(readAll(c2.token(), "quizzes", "")).containsExactly(quizC2);
        assertThat(readAll(sA1.token(), "quizzes", "")).as("a student: quizzes with a published result of theirs").containsExactlyInAnyOrder(quizAId, quizTId);
        assertThat(readAll(sA3.token(), "quizzes", "")).containsExactly(quizRId);
        assertThat(readAll(sB.token(), "quizzes", "")).containsExactly(quizBId);
        assertThat(readAll(u1.token(), "quizzes", "")).containsExactly(quizC1);
        assertThat(readAll(buyerDemo.token(), "quizzes", "")).as("and the quizzes they bought").containsExactly(quizC2);

        assertThat(code(a.admin().token(), "quizzes", "organisationId=" + b.id(), 403)).isEqualTo("FILTER_NOT_ALLOWED");
        assertThat(readAll(adminToken, "quizzes", "q=" + quizB)).containsExactly(quizBId);
        assertThat(readAll(a.admin().token(), "quizzes", "q=" + quizB)).isEmpty();
        assertThat(labels(lookup(c1.token(), "quizzes", ""))).containsExactly(quizC1Title);
    }

    // ------------------------------------------------------------------ students

    @Test
    void studentsAreThePeopleInTheCallersReportsAndNeedTwoCharacters() throws Exception {
        assertThat(code(a.admin().token(), "students", "", 400)).isEqualTo("VALIDATION_FAILED");
        assertThat(code(a.admin().token(), "students", "q=s", 400)).isEqualTo("VALIDATION_FAILED");

        assertThat(readAll(a.admin().token(), "students", "q=" + sA1.username())).containsExactly(sA1.id());
        assertThat(readAll(a.admin().token(), "students", "q=Mem Ber")).as("by name, only the own college").containsExactlyInAnyOrder(sA1.id(), sA2.id(), sA3.id());
        assertThat(readAll(a.admin().token(), "students", "q=" + sB.username())).as("never the other college").isEmpty();
        assertThat(readAll(b.admin().token(), "students", "q=Mem Ber")).containsExactly(sB.id());
        assertThat(readAll(tA1.token(), "students", "q=Mem Ber")).as("a teacher: students of their own departments").containsExactlyInAnyOrder(sA1.id(), sA3.id());
        assertThat(readAll(tA1.token(), "students", "q=" + sA2.username())).isEmpty();
        assertThat(readAll(tA2.token(), "students", "q=Mem Ber")).containsExactly(sA2.id());
        assertThat(readAll(adminToken, "students", "q=" + sB.username())).containsExactly(sB.id());
        assertThat(readAll(adminToken, "students", "q=" + sA1.username() + "&organisationId=" + b.id())).isEmpty();
        assertThat(readAll(c1.token(), "students", "q=" + u1.username())).as("a creator: the people who took their quizzes").containsExactly(u1.id());
        assertThat(readAll(c1.token(), "students", "q=" + sA1.username())).isEmpty();
        assertThat(readAll(c2.token(), "students", "q=" + u1.username())).isEmpty();

        // a student finds only themselves
        assertThat(readAll(sA1.token(), "students", "q=" + sA1.username())).containsExactly(sA1.id());
        assertThat(readAll(sA1.token(), "students", "q=" + sA2.username())).isEmpty();
        assertThat(readAll(sA1.token(), "students", "q=Mem Ber")).containsExactly(sA1.id());
        assertThat(readAll(u1.token(), "students", "q=" + u1.username())).containsExactly(u1.id());

        // by registration number, inside the college only
        String reg = jdbc.queryForObject("select registration_no from membership where user_id = ? and role = 'STUDENT'", String.class, sA1.id());
        JsonNode byReg = lookup(a.admin().token(), "students", "q=" + reg);
        assertThat(ids(byReg)).containsExactly(sA1.id());
        assertThat(byReg.get("items").get(0).get("detail").asText()).contains(sA1.username()).contains(reg);
        assertThat(readAll(b.admin().token(), "students", "q=" + reg)).isEmpty();
        assertThat(code(a.admin().token(), "students", "q=" + sA1.username() + "&organisationId=" + b.id(), 403)).isEqualTo("FILTER_NOT_ALLOWED");
    }

    // ------------------------------------------------------------------ paging, limits and headers

    @Test
    void listsArePagedByCursorWithAtMostTwentyRowsAndAreNeverCached() throws Exception {
        // three students, one at a time: every id once, the last page ends the cursor
        JsonNode first = lookup(a.admin().token(), "students", "q=Mem Ber&limit=1");
        assertThat(first.get("items")).hasSize(1);
        assertThat(first.get("nextCursor").isNull()).isFalse();
        assertThat(readAll(a.admin().token(), "students", "q=Mem Ber")).doesNotHaveDuplicates().hasSize(3);

        assertThat(ids(lookup(a.admin().token(), "students", "q=o'brien'; drop table users; --"))).as("text is never SQL").isEmpty();
        assertThat(ids(lookup(a.admin().token(), "quizzes", "q=' or '1'='1"))).isEmpty();
        assertThat(code(a.admin().token(), "departments", "limit=21", 400)).isEqualTo("BAD_REQUEST");
        assertThat(code(a.admin().token(), "departments", "limit=0", 400)).isEqualTo("BAD_REQUEST");
        assertThat(lookup(adminToken, "organisations", "limit=20").get("items").size()).isLessThanOrEqualTo(20);
        assertThat(lookup(adminToken, "organisations", "").get("items").size()).as("the default page is 20").isLessThanOrEqualTo(20);

        MockHttpServletResponse r = raw(a.admin().token(), BASE + "departments");
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getHeader("Cache-Control")).contains("no-store");
        // same list as the reports' own filter: the department is a valid filter for the caller
        get(a.admin().token(), "/api/reports/results?departmentId=" + dA1, 200);
    }
}
