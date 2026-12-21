package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 13 test world, built once per class on the shared schema "it_test": two colleges (A with two departments, three students, two teachers;
 * B with one of each), two creators (one with a free public quiz, one with a paid quiz sold twice: demo and real), a plain user who took a creator
 * quiz, learning items in each place, and every attempt taken for real through the exam API. All numbers asserted by the tests come from here.
 */
abstract class ReportsTestBase extends LearningTestBase {

    /** Mails queued by this class would wait in the shared schema in front of the mails other classes wait for: remove them when the class is done. */
    java.sql.Timestamp mailsFrom;

    @org.junit.jupiter.api.BeforeAll
    void markMailStart() {
        mailsFrom = jdbc.queryForObject("select now()", java.sql.Timestamp.class);
    }

    @org.junit.jupiter.api.AfterAll
    void removeQueuedMails() {
        jdbc.update("delete from email_outbox where status = 'QUEUED' and created_at >= ?", mailsFrom);
    }

    // college A
    College a;
    long dA1, dA2;
    Member tA1, tA2, sA1, sA2, sA3;
    String quizA, quizT, quizR;
    long quizAId, quizTId, quizRId;
    // college B
    College b;
    long dB;
    Member tB, sB;
    String quizB;
    long quizBId;
    // creators and a plain user
    Creator c1, c2;
    Person u1, buyerDemo, buyerReal;
    long quizC1, quizC2;
    String quizC1Title, quizC2Title;
    String demoRef, realRef;
    // learning items: titles
    String itemA, itemT, itemB, itemC1;

    void buildWorld() throws Exception {
        a = newCollege();
        b = newCollege();
        dA1 = dept(a, "Alpha");
        dA2 = dept(a, "Beta");
        dB = dept(b, "Gamma");
        tA1 = member(a, "TEACHER", dA1);
        tA2 = member(a, "TEACHER", dA2);
        sA1 = member(a, "STUDENT", dA1);
        sA2 = member(a, "STUDENT", dA2);
        sA3 = member(a, "STUDENT", dA1);
        tB = member(b, "TEACHER", dB);
        sB = member(b, "STUDENT", dB);

        quizAId = quiz(a.admin().token(), List.of(dA1, dA2), Map.of("passMarks", 8));
        quizTId = quiz(tA1.token(), List.of(dA1), Map.of("passMarks", 8));
        quizRId = quiz(a.admin().token(), List.of(dA1), Map.of("passMarks", 8, "maxAttempts", 3));
        quizBId = quiz(b.admin().token(), List.of(dB), Map.of("passMarks", 8));
        quizA = title(quizAId);
        quizT = title(quizTId);
        quizR = title(quizRId);
        quizB = title(quizBId);

        take(sA1.token(), quizAId, 2);
        take(sA2.token(), quizAId, 1);
        take(sA1.token(), quizTId, 2);
        take(sA3.token(), quizRId, 0);
        take(sA3.token(), quizRId, 0);
        take(sA3.token(), quizRId, 0);
        take(sB.token(), quizBId, 2);

        c1 = newCreator();
        c2 = newCreator();
        u1 = registerUser();
        quizC1 = publishedPaid(c1.token(), "Free creator quiz " + uniq("fq"), 0);
        quizC2 = publishedPaid(c2.token(), "Paid creator quiz " + uniq("pq"), 4900);
        quizC1Title = title(quizC1);
        quizC2Title = title(quizC2);
        take(u1.token(), quizC1, 1);

        // one demo sale through the real checkout, one real (Stripe) sale written the way the webhook would
        buyerDemo = registerUser();
        demoRef = post(buyerDemo.token(), "/api/quizzes/" + quizC2 + "/checkout", null, 200).get("paymentRef").asText();
        post(buyerDemo.token(), "/api/payments/demo/" + demoRef + "/complete", null, 200);
        buyerReal = registerUser();
        realRef = uniq("tst");
        long paymentId = jdbc.queryForObject("insert into payment (public_ref, user_id, quiz_id, seller_user_id, amount_paise, currency, gateway, status, commission_rate, "
                + "commission_paise, seller_amount_paise, idempotency_key, paid_at) values (?, ?, ?, ?, 10000, 'INR', 'STRIPE', 'PAID', 20, 2000, 8000, ?, now()) returning id",
                Long.class, realRef, buyerReal.id(), quizC2, c2.userId(), "idem-" + realRef);
        jdbc.update("insert into creator_earning (payment_id, seller_user_id, gross_paise, commission_paise, net_paise, status) values (?, ?, 10000, 2000, 8000, 'HELD')",
                paymentId, c2.userId());

        itemA = "Item A " + uniq("la");
        itemT = "Item T " + uniq("lt");
        itemB = "Item B " + uniq("lb");
        itemC1 = "Item C " + uniq("lc");
        Map<String, Object> college = body("BLOG", itemA);
        college.put("visibility", "COLLEGE");
        post(a.admin().token(), "/api/learning/items", college, 200);
        Map<String, Object> dept = body("BLOG", itemT);
        dept.put("visibility", "DEPARTMENT");
        dept.put("departmentIds", List.of(dA1));
        post(tA1.token(), "/api/learning/items", dept, 200);
        Map<String, Object> other = body("BLOG", itemB);
        other.put("visibility", "COLLEGE");
        post(b.admin().token(), "/api/learning/items", other, 200);
        post(c1.token(), "/api/learning/items", body("BLOG", itemC1), 200);
    }

    // ---------------------------------------------------------------- building blocks

    String title(long quizId) {
        return jdbc.queryForObject("select title from quizzes where quiz_id = ?", String.class, quizId);
    }

    static Map<String, Object> opt(String text, boolean correct) {
        return Map.of("text", text, "correct", correct);
    }

    static Map<String, Object> mcq(String text) {
        return Map.of("type", "SINGLE_CHOICE", "content", text, "marks", 5, "explanation", "Because Beta",
                "options", List.of(opt("Alpha", false), opt("Beta", true), opt("Gamma", false)));
    }

    /** A published quiz of the token's organisation with two 5-mark questions, assigned to the departments when given. */
    long quiz(String token, List<Long> depts, Map<String, Object> settings) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("title", "Qrep " + uniq("q"), "description", "About", "durationMinutes", 30));
        body.putAll(settings);
        long id = post(token, "/api/org/quizzes", body, 200).get("id").asLong();
        post(token, "/api/org/quizzes/" + id + "/questions/new", mcq("First " + uniq("x")), 200);
        post(token, "/api/org/quizzes/" + id + "/questions/new", mcq("Second " + uniq("x")), 200);
        if (depts != null) post(token, "/api/org/quizzes/" + id + "/assignments", Map.of("departmentIds", depts), 200);
        post(token, "/api/org/quizzes/" + id + "/publish", null, 200);
        return id;
    }

    /** Takes a quiz: the first {@code correct} questions right (the 5-mark ones), the rest wrong; submits; returns the attempt id. */
    long take(String token, long quizId, int correct) throws Exception {
        JsonNode attempt = post(token, "/api/attempts", Map.of("quizId", quizId), 200);
        long id = attempt.get("id").asLong();
        int i = 0;
        for (JsonNode q : attempt.get("questions")) {
            String pick = i++ < correct ? "Beta" : "Alpha";
            long option = -1;
            for (JsonNode o : q.get("options")) if (o.get("text").asText().equals(pick)) option = o.get("id").asLong();
            put(token, "/api/attempts/" + id + "/answers/" + q.get("id").asLong(), Map.of("selectedOptionIds", List.of(option)), 200);
        }
        post(token, "/api/attempts/" + id + "/submit", null, 200);
        return id;
    }

    // ---------------------------------------------------------------- reading a report

    /** One report read to the end (cursor pages of 3), with columns by key. */
    record Rep(List<String> keys, List<JsonNode> rows, int pages) {
        int idx(String key) {
            int i = keys.indexOf(key);
            assertThat(i).as("column %s of %s", key, keys).isGreaterThanOrEqualTo(0);
            return i;
        }

        String cell(JsonNode row, String key) {
            JsonNode n = row.get(idx(key));
            if (n == null || n.isNull()) return null;
            // JSON drops trailing zeros (100.0); a report number is compared with two decimals
            if (n.isFloatingPointNumber()) return n.decimalValue().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
            return n.asText();
        }

        List<String> col(String key) {
            List<String> out = new ArrayList<>();
            for (JsonNode r : rows) out.add(cell(r, key));
            return out;
        }

        Set<String> set(String key) {
            return new LinkedHashSet<>(col(key));
        }

        JsonNode row(String key, String value) {
            for (JsonNode r : rows) if (value.equals(cell(r, key))) return r;
            throw new AssertionError("no row with " + key + "=" + value + " in " + col(key));
        }

        int size() {
            return rows.size();
        }
    }

    static String q(String qs) {
        return qs == null || qs.isEmpty() ? "" : "&" + qs;
    }

    Rep read(String token, String key, String qs) throws Exception {
        return read(token, key, qs, 3);
    }

    Rep read(String token, String key, String qs, int pageSize) throws Exception {
        List<JsonNode> rows = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            JsonNode page = get(token, "/api/reports/" + key + "?limit=" + pageSize + q(qs) + (cursor == null ? "" : "&cursor=" + cursor), 200);
            if (pages++ == 0) for (JsonNode c : page.get("columns")) keys.add(c.get("key").asText());
            page.get("rows").forEach(rows::add);
            assertThat(page.get("rows").size()).isLessThanOrEqualTo(pageSize);
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asText();
            assertThat(pages).as("paging must end").isLessThan(2000);
        } while (cursor != null);
        return new Rep(keys, rows, pages);
    }

    /** The report as the status code only (for refusals). */
    JsonNode refused(String token, String key, String qs, int status) throws Exception {
        return get(token, "/api/reports/" + key + "?" + (qs.contains("limit=") ? "" : "limit=3") + q(qs).replaceFirst("^&(?=.)", qs.contains("limit=") ? "" : "&"), status);
    }

    Set<String> setOf(String... values) {
        return new LinkedHashSet<>(List.of(values));
    }

    JsonNode metrics(JsonNode dashboard) {
        return dashboard.get("metrics");
    }

    /** The value of a dashboard number card. */
    JsonNode metric(JsonNode dashboard, String key) {
        for (JsonNode m : dashboard.get("metrics")) if (m.get("key").asText().equals(key)) return m.get("value");
        throw new AssertionError("no metric " + key);
    }

    JsonNode table(JsonNode dashboard, String key) {
        for (JsonNode t : dashboard.get("tables")) if (t.get("key").asText().equals(key)) return t;
        throw new AssertionError("no table " + key);
    }

    JsonNode series(JsonNode dashboard, String key) {
        for (JsonNode t : dashboard.get("series")) if (t.get("key").asText().equals(key)) return t;
        throw new AssertionError("no series " + key);
    }

    double sum(JsonNode series) {
        double s = 0;
        for (JsonNode p : series.get("points")) s += p.get("value").asDouble();
        return s;
    }
}
