package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.ExamAutoSubmitter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 8 (piece 8b) end to end on the real PostgreSQL schema "it_test" with real JWTs: starting and resuming attempts,
 * saving answers, marking of all five question types, the deadline and the auto-submit job, written answers and their
 * evaluation, publishing (and the one result e-mail), held results, staff scope, isolation, integrity events, the frozen
 * question snapshot and the old endpoints that now run on the engine.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username=",
        "app.public-base-url=https://quiz.example"
})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ExamEngineIntegrationTest {

    static final String PW = "Passw0rd!2026";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired ExamAutoSubmitter autoSubmitter;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    final AtomicInteger seq = new AtomicInteger();
    String adminToken;

    record Person(String username, String token) {}
    record College(long id, Person admin) {}
    record Member(String token, long userId, String email) {}

    @BeforeAll
    void createPlatformAdmin() throws Exception {
        String name = uniq("padm");
        User u = new User();
        u.setUsername(name);
        u.setEmail(name + "@example.test");
        u.setFirstName("Platform");
        u.setPassword(encoder.encode(PW));
        u.setActive(true);
        Set<Role> r = new HashSet<>();
        r.add(roles.findById("ADMIN").orElseThrow());
        u.setRoles(r);
        users.save(u);
        adminToken = login(name, PW).get("jwtToken").asText();
    }

    // ------------------------------------------------------------------ helpers

    String uniq(String prefix) {
        return prefix + run + seq.incrementAndGet();
    }

    JsonNode send(HttpMethod method, String token, String url, Object body, int expected) throws Exception {
        MockHttpServletRequestBuilder b = request(method, url);
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json.writeValueAsString(body));
        var res = mvc.perform(b).andReturn().getResponse();
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as("%s %s -> %s", method, url, text).isEqualTo(expected);
        return text.isBlank() ? json.createObjectNode() : json.readTree(text);
    }

    JsonNode get(String tok, String url, int status) throws Exception { return send(HttpMethod.GET, tok, url, null, status); }
    JsonNode post(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.POST, tok, url, body, status); }
    JsonNode put(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.PUT, tok, url, body, status); }

    JsonNode login(String identifier, String password) throws Exception {
        return post(null, "/api/login", Map.of("username", identifier, "password", password), 200);
    }

    String code(JsonNode body) {
        return body.path("error").path("code").asText();
    }

    int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    String str(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    College newCollege() throws Exception {
        String user = uniq("cadm");
        JsonNode created = post(adminToken, "/api/admin/organisations", Map.of("name", "Exam College " + uniq("n"),
                "contactEmail", "c@example.test", "contactPhone", "0123456789", "address", "Main road",
                "collegeAdmin", Map.of("firstName", "Cora", "lastName", "Admin", "email", user + "@example.test", "username", user)), 200);
        String temp = created.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        return new College(created.at("/organisation/id").asLong(), new Person(user, login(user, PW).get("jwtToken").asText()));
    }

    long newDept(College c) throws Exception {
        return post(c.admin().token(), "/api/org/departments", Map.of("name", "Dept " + uniq("d")), 200).get("id").asLong();
    }

    Member memberIn(College c, String role, Long... depts) throws Exception {
        String user = uniq(role.toLowerCase().substring(0, 3));
        Map<String, Object> body = new HashMap<>(Map.of("firstName", "Mem", "lastName", "Ber", "email", user + "@example.test",
                "username", user, "role", role, "departmentIds", List.of(depts)));
        if (role.equals("STUDENT")) body.put("registrationNo", "R" + uniq("r"));
        JsonNode r = post(c.admin().token(), "/api/org/members", body, 200);
        String temp = r.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        long userId = jdbc.queryForObject("select user_id from users where username = ?", Long.class, user);
        return new Member(login(user, PW).get("jwtToken").asText(), userId, user + "@example.test");
    }

    Member registerUser() throws Exception {
        String user = uniq("stu");
        post(null, "/api/register", Map.of("firstName", "Stu", "lastName", "Dent", "username", user, "password", PW, "email", user + "@example.test"), 200);
        long userId = jdbc.queryForObject("select user_id from users where username = ?", Long.class, user);
        return new Member(login(user, PW).get("jwtToken").asText(), userId, user + "@example.test");
    }

    // question builders ------------------------------------------------------

    static Map<String, Object> opt(String text, boolean correct) {
        return Map.of("text", text, "correct", correct);
    }

    static Map<String, Object> sc(String text, String marks, String neg) {
        return Map.of("type", "SINGLE_CHOICE", "content", text, "marks", new BigDecimal(marks), "negativeMarks", new BigDecimal(neg),
                "options", List.of(opt("Alpha", false), opt("Beta", true), opt("Gamma", false)));
    }

    static Map<String, Object> mc(String text, String marks, String neg) {
        return Map.of("type", "MULTIPLE_CHOICE", "content", text, "marks", new BigDecimal(marks), "negativeMarks", new BigDecimal(neg),
                "options", List.of(opt("A", true), opt("B", true), opt("C", false), opt("D", false)));
    }

    static Map<String, Object> tf(String text, String marks) {
        return Map.of("type", "TRUE_FALSE", "content", text, "marks", new BigDecimal(marks),
                "options", List.of(opt("True", true), opt("False", false)));
    }

    static Map<String, Object> sa(String text, String marks) {
        return Map.of("type", "SHORT_ANSWER", "content", text, "marks", new BigDecimal(marks),
                "acceptedAnswers", List.of(Map.of("answer", "Paris", "caseSensitive", false)));
    }

    static Map<String, Object> essay(String text, String marks) {
        return Map.of("type", "DESCRIPTIVE", "content", text, "marks", new BigDecimal(marks));
    }

    /** A published quiz owned by the token's organisation with the given questions. */
    long quiz(String token, Map<String, Object> settings, List<Map<String, Object>> questions) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("title", "Exam " + uniq("q"), "description", "About", "durationMinutes", 30));
        body.putAll(settings);
        long id = post(token, "/api/org/quizzes", body, 200).get("id").asLong();
        for (Map<String, Object> q : questions) post(token, "/api/org/quizzes/" + id + "/questions/new", q, 200);
        post(token, "/api/org/quizzes/" + id + "/publish", null, 200);
        return id;
    }

    long simple(String token, Map<String, Object> settings, String... texts) throws Exception {
        List<Map<String, Object>> qs = new ArrayList<>();
        for (String t : texts) qs.add(sc(t, "5", "0"));
        return quiz(token, settings, qs);
    }

    /** Single 4 (-1), multiple 6 (-2), true/false 2, short answer 3, written 10: 25 marks, 12 to pass. */
    long mixedQuiz(String token, Map<String, Object> extra) throws Exception {
        Map<String, Object> settings = new HashMap<>(Map.of("negativeMarking", true, "passMarks", 12));
        settings.putAll(extra);
        return quiz(token, settings, List.of(sc("SC", "4", "1"), mc("MC", "6", "2"), tf("TF", "2"), sa("SA", "3"), essay("ESSAY", "10")));
    }

    JsonNode start(String token, long quizId, int expected) throws Exception {
        return post(token, "/api/attempts", Map.of("quizId", quizId), expected);
    }

    static JsonNode question(JsonNode attempt, String text) {
        for (JsonNode q : attempt.get("questions")) if (q.get("text").asText().equals(text)) return q;
        throw new AssertionError("no question " + text);
    }

    static long optionId(JsonNode q, String text) {
        for (JsonNode o : q.get("options")) if (o.get("text").asText().equals(text)) return o.get("id").asLong();
        throw new AssertionError("no option " + text);
    }

    long qid(JsonNode attempt, String text) {
        return question(attempt, text).get("id").asLong();
    }

    void answer(String token, JsonNode attempt, String questionText, Object body) throws Exception {
        put(token, "/api/attempts/" + attempt.get("id").asLong() + "/answers/" + qid(attempt, questionText), body, 200);
    }

    JsonNode submit(String token, long attemptId) throws Exception {
        return post(token, "/api/attempts/" + attemptId + "/submit", null, 200);
    }

    JsonNode staffDetail(String token, long attemptId) throws Exception {
        return get(token, "/api/org/attempts/" + attemptId, 200);
    }

    static Map<String, Object> picks(Long... ids) {
        return Map.of("selectedOptionIds", List.of(ids));
    }

    void assertNoSecrets(JsonNode node) {
        String text = node.toString();
        assertThat(text).as("a student payload must not flag options as correct").doesNotContainPattern("\"correct\":(true|false)");
        for (String key : new String[]{"acceptedAnswers", "\"explanation\"", "autoMarks", "awardedMarks", "isCorrect"}) {
            assertThat(text).as("a student payload must not contain %s", key).doesNotContain(key);
        }
    }

    // ------------------------------------------------------------------ 1. the whole flow with a written answer

    @Test
    void fullFlowWithAWrittenAnswerMarksEvaluatesPublishesAndEmailsOnce() throws Exception {
        Member student = registerUser();
        long quiz = mixedQuiz(adminToken, Map.of());
        JsonNode a = start(student.token(), quiz, 200);
        long id = a.get("id").asLong();
        assertThat(a.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(a.get("resultState").asText()).isEqualTo("IN_PROGRESS");
        assertThat(a.get("questions")).hasSize(5);
        assertThat(Instant.parse(a.get("deadlineAt").asText())).isAfter(Instant.parse(a.get("serverNow").asText()));
        assertThat(Duration.between(Instant.parse(a.get("startedAt").asText()), Instant.parse(a.get("deadlineAt").asText()))).isEqualTo(Duration.ofMinutes(30));
        assertNoSecrets(a);

        answer(student.token(), a, "SC", Map.of("selectedOptionIds", List.of(optionId(question(a, "SC"), "Alpha")), "visited", true)); // wrong: -1
        answer(student.token(), a, "MC", picks(optionId(question(a, "MC"), "B"), optionId(question(a, "MC"), "A")));               // exact set: +6
        answer(student.token(), a, "TF", picks(optionId(question(a, "TF"), "True")));                                              // +2
        answer(student.token(), a, "SA", Map.of("textAnswer", "  PARIS  "));                                                       // +3
        answer(student.token(), a, "ESSAY", Map.of("textAnswer", "A long essay", "markedForReview", true));

        // resume gives back the saved state, with the same attempt
        JsonNode again = start(student.token(), quiz, 200);
        assertThat(again.get("id").asLong()).isEqualTo(id);
        assertThat(again.get("resumed").asBoolean()).isTrue();
        assertThat(question(again, "SA").at("/answer/textAnswer").asText()).isEqualTo("  PARIS  ");
        assertThat(question(again, "ESSAY").at("/answer/markedForReview").asBoolean()).isTrue();
        assertThat(question(again, "SC").at("/answer/visited").asBoolean()).isTrue();
        assertThat(count("select count(*) from attempt_event where attempt_id = ? and type = 'RESUMED'", id)).isEqualTo(1);
        assertThat(count("select count(*) from quiz_attempt where quiz_id = ? and status = 'IN_PROGRESS'", quiz)).isEqualTo(1);
        assertNoSecrets(again);

        // submit: the written answer waits for the evaluator, the student sees no score
        JsonNode done = submit(student.token(), id);
        assertThat(done.get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(done.get("resultState").asText()).isEqualTo("AWAITING_EVALUATION");
        assertThat(done.get("resultMessage").asText()).isEqualTo("Awaiting evaluation");
        assertThat(done.path("result").isNull() || done.path("result").isMissingNode()).isTrue();
        assertThat(submit(student.token(), id).get("status").asText()).isEqualTo("SUBMITTED"); // idempotent
        assertThat(code(put(student.token(), "/api/attempts/" + id + "/answers/" + qid(a, "SC"), Map.of(), 409))).isEqualTo("ATTEMPT_CLOSED");
        assertThat(code(post(student.token(), "/api/attempts/" + id + "/events", Map.of("events", List.of(Map.of("type", "TAB_HIDDEN"))), 409))).isEqualTo("ATTEMPT_CLOSED");
        JsonNode mine = get(student.token(), "/api/me/attempts", 200).get("items").get(0);
        assertThat(mine.get("id").asLong()).isEqualTo(id);
        assertThat(mine.get("resultMessage").asText()).isEqualTo("Awaiting evaluation");

        // staff see the marks so far and the correct answers
        JsonNode d = staffDetail(adminToken, id);
        assertThat(d.get("score").decimalValue()).isEqualByComparingTo("10");   // -1 + 6 + 2 + 3
        assertThat(d.get("maxScore").decimalValue()).isEqualByComparingTo("25");
        assertThat(d.get("pendingCount").asInt()).isEqualTo(1);
        assertThat(d.get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(d.get("submitReason").asText()).isEqualTo("MANUAL");
        assertThat(d.get("correctCount").asInt()).isEqualTo(3);
        assertThat(d.get("incorrectCount").asInt()).isEqualTo(1);
        assertThat(d.get("attemptedCount").asInt()).isEqualTo(5);
        long essayId = 0;
        for (JsonNode x : d.get("answers")) if (x.get("text").asText().equals("ESSAY")) {
            assertThat(x.get("needsEvaluation").asBoolean()).isTrue();
            essayId = x.get("questionId").asLong();
        }
        assertThat(d.toString()).contains("\"correct\":true");
        assertThat(count("select count(*) from quiz_results where user_id = ?", student.userId())).isZero();

        // evaluation: range, type and state checks
        String evalUrl = "/api/org/attempts/" + id + "/answers/" + essayId + "/evaluation";
        assertThat(code(put(adminToken, evalUrl, Map.of("awardedMarks", 10.5), 400))).isEqualTo("VALIDATION_FAILED");
        put(adminToken, evalUrl, Map.of("awardedMarks", -1), 400);
        put(adminToken, evalUrl, Map.of("awardedMarks", 1.234), 400);
        put(adminToken, evalUrl, Map.of(), 400);
        assertThat(code(put(adminToken, "/api/org/attempts/" + id + "/answers/" + qid(a, "SC") + "/evaluation", Map.of("awardedMarks", 1), 409))).isEqualTo("NOT_A_WRITTEN_ANSWER");
        put(adminToken, "/api/org/attempts/" + id + "/answers/987654321/evaluation", Map.of("awardedMarks", 1), 404);
        JsonNode evaluated = put(adminToken, evalUrl, Map.of("awardedMarks", 7.5, "comment", "Good <b>effort</b>"), 200);
        assertThat(evaluated.get("status").asText()).isEqualTo("EVALUATED");
        assertThat(evaluated.get("score").decimalValue()).isEqualByComparingTo("17.5");
        assertThat(evaluated.get("passed").asBoolean()).isTrue();
        assertThat(evaluated.get("pendingCount").asInt()).isZero();
        assertThat(count("select count(*) from audit_log where action = 'ATTEMPT_EVALUATED' and target_id = ?", id)).isEqualTo(1);
        assertThat(put(adminToken, evalUrl, Map.of("awardedMarks", 8), 200).get("score").decimalValue()).isEqualByComparingTo("18"); // changeable until published
        put(adminToken, evalUrl, Map.of("awardedMarks", 7.5), 200);

        // evaluated, not yet published: the student still sees no score
        JsonNode held = get(student.token(), "/api/attempts/" + id, 200);
        assertThat(held.get("resultState").asText()).isEqualTo("RESULTS_HELD");
        assertThat(held.get("resultMessage").asText()).isEqualTo("Results held");
        assertThat(held.path("result").isNull() || held.path("result").isMissingNode()).isTrue();

        // publish: one e-mail, one audit row, the old results table gets the result
        JsonNode pub = post(adminToken, "/api/org/quizzes/" + quiz + "/results/publish", Map.of("attemptIds", List.of(id)), 200);
        assertThat(pub.get("published").asInt()).isEqualTo(1);
        assertThat(count("select count(*) from email_outbox where dedupe_key = ? and template = 'result-published' and to_address = ?", "result:" + id, student.email())).isEqualTo(1);
        JsonNode pub2 = post(adminToken, "/api/org/quizzes/" + quiz + "/results/publish", Map.of("attemptIds", List.of(id, 987654321L)), 200);
        assertThat(pub2.get("published").asInt()).isZero();
        assertThat(pub2.get("skipped").toString()).contains("ALREADY_PUBLISHED").contains("NOT_FOUND");
        assertThat(post(adminToken, "/api/org/quizzes/" + quiz + "/results/publish", null, 200).get("published").asInt()).isZero();
        assertThat(count("select count(*) from email_outbox where dedupe_key = ?", "result:" + id)).isEqualTo(1);
        assertThat(count("select count(*) from audit_log where action = 'RESULTS_PUBLISHED' and target_id = ?", quiz)).isEqualTo(1);
        assertThat(code(put(adminToken, evalUrl, Map.of("awardedMarks", 1), 409))).isEqualTo("ATTEMPT_PUBLISHED");
        String html = str("select body_html from email_outbox where dedupe_key = ?", "result:" + id);
        assertThat(html).contains("https://quiz.example/quizResults/").doesNotContain("17.5");

        JsonNode fin = get(student.token(), "/api/attempts/" + id, 200);
        assertThat(fin.get("resultState").asText()).isEqualTo("PUBLISHED");
        assertThat(fin.at("/result/score").decimalValue()).isEqualByComparingTo("17.5");
        assertThat(fin.at("/result/maxScore").decimalValue()).isEqualByComparingTo("25");
        assertThat(fin.at("/result/passed").asBoolean()).isTrue();
        assertThat(fin.at("/result/correct").asInt()).isEqualTo(3);
        assertThat(fin.at("/result/incorrect").asInt()).isEqualTo(1);
        assertThat(fin.at("/result/attempted").asInt()).isEqualTo(5);
        assertThat(fin.at("/result/unattempted").asInt()).isZero();
        assertNoSecrets(fin);
        assertThat(count("select count(*) from quiz_results where user_id = ? and quiz_quiz_id = ?", student.userId(), quiz)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select legacy_result_id is not null from quiz_attempt where id = ?", Boolean.class, id)).isTrue();
        JsonNode legacy = get(student.token(), "/api/quizResult/?userId=" + student.userId(), 200);
        assertThat(legacy).hasSize(1);
        assertThat(legacy.get(0).get("totalObtainedMarks").floatValue()).isEqualTo(17.5f);
    }

    // ------------------------------------------------------------------ 2. objective quizzes, held results, floor at zero

    @Test
    void objectiveResultsShowAtOnceUnlessTheQuizHoldsThem() throws Exception {
        Member s1 = registerUser(), s2 = registerUser();
        long open = quiz(adminToken, Map.of("negativeMarking", true), List.of(sc("Q1", "4", "2"), sc("Q2", "4", "2")));
        JsonNode a = start(s1.token(), open, 200);
        answer(s1.token(), a, "Q1", picks(optionId(question(a, "Q1"), "Alpha")));  // -2
        answer(s1.token(), a, "Q2", picks(optionId(question(a, "Q2"), "Gamma")));  // -2
        JsonNode done = submit(s1.token(), a.get("id").asLong());
        assertThat(done.get("status").asText()).isEqualTo("PUBLISHED");
        assertThat(done.at("/result/score").decimalValue()).isEqualByComparingTo("0"); // floored at 0
        assertThat(done.at("/result/incorrect").asInt()).isEqualTo(2);
        assertThat(count("select count(*) from email_outbox where dedupe_key = ?", "result:" + a.get("id").asLong())).isZero();

        long hold = simple(adminToken, Map.of("holdResults", true), "H1");
        assertThat(get(adminToken, "/api/org/quizzes/" + hold, 200).get("holdResults").asBoolean()).isTrue();
        assertThat(post(adminToken, "/api/org/quizzes/" + hold + "/duplicate", null, 200).get("holdResults").asBoolean()).isTrue();
        JsonNode h = start(s2.token(), hold, 200);
        answer(s2.token(), h, "H1", picks(optionId(question(h, "H1"), "Beta")));
        JsonNode submitted = submit(s2.token(), h.get("id").asLong());
        assertThat(submitted.get("status").asText()).isEqualTo("EVALUATED");
        assertThat(submitted.get("resultState").asText()).isEqualTo("RESULTS_HELD");
        assertThat(submitted.path("result").isNull() || submitted.path("result").isMissingNode()).isTrue();
        assertThat(code(post(s2.token(), "/api/quizResult/submit?quizId=" + hold, Map.of(), 409))).isEqualTo("REQUIRES_EXAM_ENGINE");
        assertThat(post(adminToken, "/api/org/quizzes/" + hold + "/results/publish", null, 200).get("published").asInt()).isEqualTo(1);
        assertThat(get(s2.token(), "/api/attempts/" + h.get("id").asLong(), 200).at("/result/score").decimalValue()).isEqualByComparingTo("5");
        assertThat(count("select count(*) from email_outbox where dedupe_key = ?", "result:" + h.get("id").asLong())).isEqualTo(1);
    }

    // ------------------------------------------------------------------ 3. one running attempt, resume, limits

    @Test
    void oneRunningAttemptPerStudentEvenWithConcurrentStarts() throws Exception {
        Member student = registerUser();
        long quiz = simple(adminToken, Map.of(), "Q1");
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Long>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                go.await();
                return start(student.token(), quiz, 200).get("id").asLong();
            }));
        }
        go.countDown();
        Set<Long> ids = new HashSet<>();
        for (Future<Long> f : results) ids.add(f.get());
        pool.shutdown();
        assertThat(ids).hasSize(1);
        assertThat(count("select count(*) from quiz_attempt where quiz_id = ? and user_id = ?", quiz, student.userId())).isEqualTo(1);
        // the database itself refuses a second running attempt
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () -> jdbc.update(
                "insert into quiz_attempt (quiz_id, user_id, organisation_id, attempt_no, status, started_at, deadline_at, question_order, option_order, question_snapshot) "
                        + "select quiz_id, user_id, organisation_id, 9, status, started_at, deadline_at, question_order, option_order, question_snapshot from quiz_attempt where quiz_id = ?", quiz));
    }

    @Test
    void attemptLimitWindowAndResumeRules() throws Exception {
        Member student = registerUser(), other = registerUser();
        long quiz = simple(adminToken, Map.of("maxAttempts", 1), "Q1");
        JsonNode a = start(student.token(), quiz, 200);
        // closing the window while the attempt runs does not stop the student resuming it
        jdbc.update("update quizzes set starts_at = now() - interval '2 day', ends_at = now() - interval '1 day' where quiz_id = ?", quiz);
        assertThat(start(student.token(), quiz, 200).get("id").asLong()).isEqualTo(a.get("id").asLong());
        assertThat(code(start(other.token(), quiz, 409))).isEqualTo("EXAM_CLOSED");
        submit(student.token(), a.get("id").asLong());
        jdbc.update("update quizzes set starts_at = null, ends_at = null where quiz_id = ?", quiz);
        assertThat(code(start(student.token(), quiz, 409))).isEqualTo("ATTEMPTS_EXHAUSTED");
        start(other.token(), quiz, 200);
    }

    @Test
    void startRulesVisibilityAndEmptyQuiz() throws Exception {
        Member student = registerUser();
        College c = newCollege();
        long deptA = newDept(c);
        Member inCollege = memberIn(c, "STUDENT", deptA);
        long draft = post(adminToken, "/api/org/quizzes", Map.of("title", "Draft " + uniq("d"), "durationMinutes", 5), 200).get("id").asLong();
        start(student.token(), draft, 404);
        assertThat(code(start(adminToken, draft, 409))).isEqualTo("QUIZ_NOT_PUBLISHED");

        long college = post(c.admin().token(), "/api/org/quizzes", Map.of("title", "College " + uniq("q"), "durationMinutes", 5), 200).get("id").asLong();
        post(c.admin().token(), "/api/org/quizzes/" + college + "/questions/new", sc("Q1", "5", "0"), 200);
        post(c.admin().token(), "/api/org/quizzes/" + college + "/publish", null, 200);
        start(inCollege.token(), college, 404);   // not assigned to the department yet
        post(c.admin().token(), "/api/org/quizzes/" + college + "/assignments", Map.of("departmentIds", List.of(deptA)), 200);
        start(inCollege.token(), college, 200);
        start(student.token(), college, 404);
        start(null, college, 401);

        long empty = simple(adminToken, Map.of(), "E1");
        jdbc.update("update questions set status = 'ARCHIVED' where ques_id in (select question_id from quiz_question where quiz_id = ?)", empty);
        assertThat(code(start(student.token(), empty, 409))).isEqualTo("QUIZ_EMPTY");
        assertThat(count("select count(*) from quiz_attempt where quiz_id = ?", empty)).isZero();
    }

    // ------------------------------------------------------------------ 4. answers

    @Test
    void savingAnswersValidatesEveryRuleAndIsIdempotent() throws Exception {
        Member student = registerUser(), other = registerUser();
        long quiz = mixedQuiz(adminToken, Map.of());
        JsonNode a = start(student.token(), quiz, 200);
        long id = a.get("id").asLong();
        String base = "/api/attempts/" + id + "/answers/";
        long sc = qid(a, "SC"), mc = qid(a, "MC"), tf = qid(a, "TF"), sa = qid(a, "SA"), essay = qid(a, "ESSAY");
        long alpha = optionId(question(a, "SC"), "Alpha"), beta = optionId(question(a, "SC"), "Beta"), optA = optionId(question(a, "MC"), "A");
        long trueId = optionId(question(a, "TF"), "True"), falseId = optionId(question(a, "TF"), "False");

        put(student.token(), base + sc, picks(alpha, beta), 400);          // two options on a single choice
        put(student.token(), base + tf, picks(trueId, falseId), 400);      // two options on true/false
        put(student.token(), base + sc, picks(optA), 400);                 // an option of another question
        put(student.token(), base + sc, picks(999999999L), 400);
        put(student.token(), base + sc, Map.of("textAnswer", "hello"), 400);
        put(student.token(), base + sa, picks(alpha), 400);
        put(student.token(), base + sa, Map.of("textAnswer", "x".repeat(1001)), 400);
        put(student.token(), base + essay, Map.of("textAnswer", "x".repeat(10001)), 400);
        put(student.token(), base + 987654321L, Map.of("textAnswer", "x"), 404);
        assertThat(count("select count(*) from attempt_answer where attempt_id = ? and (text_answer is not null or selected_option_ids is not null)", id)).isZero();

        put(student.token(), base + sc, picks(alpha), 200);
        put(student.token(), base + sc, picks(alpha), 200);                // idempotent
        put(student.token(), base + sc, picks(beta), 200);                 // replaces
        put(student.token(), base + essay, Map.of("textAnswer", "x".repeat(10000)), 200);
        assertThat(count("select count(*) from attempt_answer where attempt_id = ? and question_id = ?", id, sc)).isEqualTo(1);
        assertThat(str("select selected_option_ids::text from attempt_answer where attempt_id = ? and question_id = ?", id, sc)).isEqualTo("[" + beta + "]");
        JsonNode saved = put(student.token(), base + sa, Map.of("textAnswer", "Paris"), 200);
        assertThat(saved.get("saved").asInt()).isEqualTo(1);
        assertThat(saved.get("deadlineAt").asText()).isNotBlank();

        // batch: validated as a whole, nothing saved when one entry is wrong; up to 200
        String batch = "/api/attempts/" + id + "/answers";
        put(student.token(), batch, Map.of("answers", List.of(Map.of("questionId", mc, "selectedOptionIds", List.of(optA)),
                Map.of("questionId", sc, "selectedOptionIds", List.of(alpha, beta)))), 400);
        assertThat(count("select count(*) from attempt_answer where attempt_id = ? and question_id = ? and selected_option_ids is not null", id, mc)).isZero();
        put(student.token(), batch, Map.of("answers", List.of(Map.of("questionId", mc, "selectedOptionIds", List.of(optA)),
                Map.of("questionId", sc, "selectedOptionIds", List.of(alpha), "markedForReview", true))), 200);
        assertThat(jdbc.queryForObject("select marked_for_review from attempt_answer where attempt_id = ? and question_id = ?", Boolean.class, id, sc)).isTrue();
        List<Map<String, Object>> many = new ArrayList<>();
        for (int i = 0; i < 201; i++) many.add(Map.of("questionId", sc, "visited", true));
        put(student.token(), batch, Map.of("answers", many), 400);
        put(student.token(), batch, Map.of("answers", many.subList(0, 200)), 200);

        // somebody else's attempt is a 404 for every call
        get(other.token(), "/api/attempts/" + id, 404);
        post(other.token(), "/api/attempts/" + id + "/submit", null, 404);
        put(other.token(), base + sc, Map.of(), 404);
        put(other.token(), batch, Map.of("answers", List.of(Map.of("questionId", sc))), 404);
        post(other.token(), "/api/attempts/" + id + "/events", Map.of("events", List.of(Map.of("type", "TAB_HIDDEN"))), 404);
        get(null, "/api/attempts/" + id, 401);
        get(student.token(), "/api/attempts/987654321", 404);
        assertThat(get(other.token(), "/api/me/attempts", 200).get("items")).isEmpty();
    }

    // ------------------------------------------------------------------ 5. time

    @Test
    void theDeadlineClosesSavesAndTheJobSubmitsForgottenAttempts() throws Exception {
        Member s1 = registerUser(), s2 = registerUser(), s3 = registerUser(), s4 = registerUser();
        long quiz = simple(adminToken, Map.of(), "Q1", "Q2");

        JsonNode forgotten = start(s1.token(), quiz, 200);
        answer(s1.token(), forgotten, "Q1", picks(optionId(question(forgotten, "Q1"), "Beta")));
        long fid = forgotten.get("id").asLong();
        jdbc.update("update quiz_attempt set started_at = now() - interval '1 hour', deadline_at = now() - interval '10 minutes' where id = ?", fid);
        JsonNode running = start(s2.token(), quiz, 200);
        JsonNode inGrace = start(s3.token(), quiz, 200);
        jdbc.update("update quiz_attempt set started_at = now() - interval '31 minutes', deadline_at = now() - interval '2 seconds' where id = ?", inGrace.get("id").asLong());

        assertThat(code(put(s1.token(), "/api/attempts/" + fid + "/answers/" + qid(forgotten, "Q2"), Map.of("visited", true), 409))).isEqualTo("ATTEMPT_CLOSED");
        assertThat(autoSubmitter.runOnce()).isGreaterThanOrEqualTo(1);
        assertThat(str("select status || '/' || submit_reason from quiz_attempt where id = ?", fid)).isEqualTo("PUBLISHED/AUTO_SERVER");
        assertThat(jdbc.queryForObject("select score from quiz_attempt where id = ?", BigDecimal.class, fid)).isEqualByComparingTo("5");
        assertThat(count("select count(*) from attempt_answer where attempt_id = ?", fid)).isEqualTo(2); // a row exists for every question
        assertThat(str("select status from quiz_attempt where id = ?", running.get("id").asLong())).isEqualTo("IN_PROGRESS");
        assertThat(str("select status from quiz_attempt where id = ?", inGrace.get("id").asLong())).isEqualTo("IN_PROGRESS");
        assertThat(get(s1.token(), "/api/attempts/" + fid, 200).get("resultState").asText()).isEqualTo("PUBLISHED");

        // inside the grace saves still work; after the grace they do not, and the student's own late submit is TIME_UP
        put(s3.token(), "/api/attempts/" + inGrace.get("id").asLong() + "/answers/" + qid(inGrace, "Q1"), Map.of("visited", true), 200);
        jdbc.update("update quiz_attempt set started_at = now() - interval '40 minutes', deadline_at = now() - interval '10 minutes' where id = ?", inGrace.get("id").asLong());
        assertThat(code(put(s3.token(), "/api/attempts/" + inGrace.get("id").asLong() + "/answers/" + qid(inGrace, "Q1"), Map.of("visited", true), 409))).isEqualTo("ATTEMPT_CLOSED");
        submit(s3.token(), inGrace.get("id").asLong());
        assertThat(str("select submit_reason from quiz_attempt where id = ?", inGrace.get("id").asLong())).isEqualTo("TIME_UP");

        // starting again after the time ran out closes the old attempt, then a new one begins
        JsonNode old = start(s4.token(), quiz, 200);
        jdbc.update("update quiz_attempt set started_at = now() - interval '2 hour', deadline_at = now() - interval '1 hour' where id = ?", old.get("id").asLong());
        JsonNode fresh = start(s4.token(), quiz, 200);
        assertThat(fresh.get("id").asLong()).isNotEqualTo(old.get("id").asLong());
        assertThat(fresh.get("attemptNo").asInt()).isEqualTo(2);
        assertThat(fresh.get("resumed").asBoolean()).isFalse();
        assertThat(str("select submit_reason from quiz_attempt where id = ?", old.get("id").asLong())).isEqualTo("AUTO_SERVER");
    }

    // ------------------------------------------------------------------ 6. shuffle and snapshot

    @Test
    void questionsAndOptionsAreShuffledPerStudentAndStayFixedOnResume() throws Exception {
        List<Map<String, Object>> qs = new ArrayList<>();
        List<String> natural = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            qs.add(sc("Q" + i, "1", "0"));
            natural.add("Q" + i);
        }
        long quiz = quiz(adminToken, Map.of("shuffleQuestions", true, "shuffleOptions", true), qs);
        long plainQuiz = quiz(adminToken, Map.of(), qs);
        boolean questionsDiffer = false, optionsDiffer = false;
        for (int i = 0; i < 4; i++) {
            Member s = registerUser();
            JsonNode a = start(s.token(), quiz, 200);
            List<String> order = new ArrayList<>();
            List<Long> first = new ArrayList<>();
            for (JsonNode q : a.get("questions")) {
                order.add(q.get("text").asText());
                first.add(q.get("id").asLong());
                if (!q.get("options").get(0).get("text").asText().equals("Alpha")) optionsDiffer = true;
            }
            assertThat(order).containsExactlyInAnyOrderElementsOf(natural);
            if (!order.equals(natural)) questionsDiffer = true;
            List<Long> again = new ArrayList<>();
            for (JsonNode q : start(s.token(), quiz, 200).get("questions")) again.add(q.get("id").asLong());
            assertThat(again).isEqualTo(first);
            JsonNode plain = start(s.token(), plainQuiz, 200);
            List<String> plainOrder = new ArrayList<>();
            plain.get("questions").forEach(q -> plainOrder.add(q.get("text").asText()));
            assertThat(plainOrder).isEqualTo(natural);
            assertThat(plain.get("questions").get(0).get("options").get(0).get("text").asText()).isEqualTo("Alpha");
        }
        assertThat(questionsDiffer).as("some student got a shuffled question order").isTrue();
        assertThat(optionsDiffer).as("some student got shuffled options").isTrue();
    }

    @Test
    void laterEditsOfTheQuestionNeverChangeAStartedAttempt() throws Exception {
        Member student = registerUser();
        long quiz = simple(adminToken, Map.of(), "Snap");
        JsonNode a = start(student.token(), quiz, 200);
        long qid = qid(a, "Snap");
        long beta = optionId(question(a, "Snap"), "Beta");
        // the question is turned upside down behind the student's back
        jdbc.update("update question_option set is_correct = (text = 'Alpha') where question_id = ?", qid);
        jdbc.update("update quiz_question set marks_override = 2 where quiz_id = ?", quiz);
        put(student.token(), "/api/attempts/" + a.get("id").asLong() + "/answers/" + qid, picks(beta), 200);
        JsonNode done = submit(student.token(), a.get("id").asLong());
        assertThat(done.at("/result/score").decimalValue()).isEqualByComparingTo("5");
        JsonNode d = staffDetail(adminToken, a.get("id").asLong());
        assertThat(d.get("answers").get(0).get("marks").decimalValue()).isEqualByComparingTo("5");
    }

    // ------------------------------------------------------------------ 7. events and the live monitor

    @Test
    void integrityEventsAreCappedAtFiveHundredRowsButAllAreCounted() throws Exception {
        Member student = registerUser();
        long quiz = simple(adminToken, Map.of(), "Q1");
        JsonNode a = start(student.token(), quiz, 200);
        long id = a.get("id").asLong();
        String url = "/api/attempts/" + id + "/events";
        List<Map<String, Object>> fifty = new ArrayList<>();
        for (int i = 0; i < 50; i++) fifty.add(Map.of("type", "TAB_HIDDEN", "details", "away " + i));
        for (int i = 0; i < 11; i++) post(student.token(), url, Map.of("events", fifty), 204);
        post(student.token(), url, Map.of("events", List.of(Map.of("type", "TAB_VISIBLE"), Map.of("type", "FULLSCREEN_ENTER"))), 204);
        assertThat(count("select count(*) from attempt_event where attempt_id = ?", id)).isEqualTo(500);
        assertThat(count("select event_count from quiz_attempt where id = ?", id)).isEqualTo(552);
        assertThat(count("select integrity_count from quiz_attempt where id = ?", id)).isEqualTo(550);

        List<Map<String, Object>> tooMany = new ArrayList<>(fifty);
        tooMany.add(Map.of("type", "BLUR"));
        post(student.token(), url, Map.of("events", tooMany), 400);
        post(student.token(), url, Map.of("events", List.of()), 400);
        post(student.token(), url, "{\"events\":[{\"type\":\"NOT_A_TYPE\"}]}", 400);

        JsonNode d = staffDetail(adminToken, id);
        assertThat(d.get("events")).hasSize(500);
        assertThat(d.get("eventCount").asInt()).isEqualTo(552);
        assertThat(d.get("integrityCount").asInt()).isEqualTo(550);
        assertThat(d.at("/eventSummary/TAB_HIDDEN").asLong()).isEqualTo(500);
        assertThat(get(adminToken, "/api/org/quizzes/" + quiz + "/attempts", 200).get("items").get(0).get("integrityCount").asInt()).isEqualTo(550);
        JsonNode live = get(adminToken, "/api/org/quizzes/" + quiz + "/attempts/live", 200).get("items");
        assertThat(live).hasSize(1);
        assertThat(live.get(0).get("integrityCount").asInt()).isEqualTo(550);
        assertThat(live.get(0).get("questionCount").asInt()).isEqualTo(1);
        assertThat(live.get(0).get("answeredCount").asInt()).isZero();
        assertThat(live.get(0).get("secondsLeft").asLong()).isBetween(1700L, 1800L);
        answer(student.token(), a, "Q1", picks(optionId(question(a, "Q1"), "Beta")));
        assertThat(get(adminToken, "/api/org/quizzes/" + quiz + "/attempts/live", 200).get("items").get(0).get("answeredCount").asInt()).isEqualTo(1);
        submit(student.token(), id);
        assertThat(get(adminToken, "/api/org/quizzes/" + quiz + "/attempts/live", 200).get("items")).isEmpty();
    }

    // ------------------------------------------------------------------ 8. staff scope and isolation

    @Test
    void teachersSeeTheirDepartmentsCollegeAdminsSeeAllAndOthersGetA404() throws Exception {
        College a = newCollege(), b = newCollege();
        long d1 = newDept(a), d2 = newDept(a);
        Member t1 = memberIn(a, "TEACHER", d1), t2 = memberIn(a, "TEACHER", d2);
        Member s1 = memberIn(a, "STUDENT", d1), s2 = memberIn(a, "STUDENT", d2);
        Member outsider = memberIn(b, "STUDENT", newDept(b));
        String admin = a.admin().token();
        long quiz = post(admin, "/api/org/quizzes", Map.of("title", "Scope " + uniq("q"), "durationMinutes", 10, "holdResults", true), 200).get("id").asLong();
        post(admin, "/api/org/quizzes/" + quiz + "/questions/new", sc("Q1", "5", "0"), 200);
        post(admin, "/api/org/quizzes/" + quiz + "/assignments", Map.of("departmentIds", List.of(d1, d2)), 200);
        post(admin, "/api/org/quizzes/" + quiz + "/publish", null, 200);
        long att1 = start(s1.token(), quiz, 200).get("id").asLong();
        submit(s1.token(), att1);
        long att2 = start(s2.token(), quiz, 200).get("id").asLong();
        submit(s2.token(), att2);
        start(outsider.token(), quiz, 404);
        String list = "/api/org/quizzes/" + quiz + "/attempts";

        assertThat(get(admin, list, 200).get("items")).hasSize(2);
        JsonNode first = get(admin, list + "?limit=1", 200);
        assertThat(first.get("items")).hasSize(1);
        assertThat(first.get("nextCursor").isNull()).isFalse();
        JsonNode second = get(admin, list + "?limit=1&cursor=" + first.get("nextCursor").asLong(), 200);
        assertThat(second.get("items").get(0).get("id").asLong()).isNotEqualTo(first.get("items").get(0).get("id").asLong());
        assertThat(second.get("nextCursor").isNull()).isTrue();
        assertThat(get(admin, list + "?status=EVALUATED", 200).get("items")).hasSize(2);
        assertThat(get(admin, list + "?status=IN_PROGRESS", 200).get("items")).isEmpty();
        JsonNode byName = get(admin, list + "?q=" + s1.email().split("@")[0], 200).get("items");
        assertThat(byName).hasSize(1);
        assertThat(byName.get(0).at("/student/userId").asLong()).isEqualTo(s1.userId());
        String reg = byName.get(0).at("/student/registrationNo").asText();
        assertThat(reg).startsWith("R");
        assertThat(get(admin, list + "?q=" + reg, 200).get("items")).hasSize(1);
        assertThat(get(admin, list + "?q=zzzznobody", 200).get("items")).isEmpty();

        // teacher 1 sees student 1 only; the other attempt is a 404 for detail, marking and publishing
        JsonNode mine = get(t1.token(), list, 200).get("items");
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).get("id").asLong()).isEqualTo(att1);
        get(t1.token(), "/api/org/attempts/" + att1, 200);
        get(t1.token(), "/api/org/attempts/" + att2, 404);
        assertThat(get(t2.token(), list, 200).get("items").get(0).get("id").asLong()).isEqualTo(att2);
        long qid = jdbc.queryForObject("select question_id from quiz_question where quiz_id = ?", Long.class, quiz);
        put(t1.token(), "/api/org/attempts/" + att2 + "/answers/" + qid + "/evaluation", Map.of("awardedMarks", 1), 404);
        JsonNode pub = post(t1.token(), "/api/org/quizzes/" + quiz + "/results/publish", Map.of("attemptIds", List.of(att1, att2)), 200);
        assertThat(pub.get("published").asInt()).isEqualTo(1);
        assertThat(pub.get("skipped").toString()).contains("NOT_FOUND");
        assertThat(str("select status from quiz_attempt where id = ?", att2)).isEqualTo("EVALUATED");
        assertThat(post(t1.token(), "/api/org/quizzes/" + quiz + "/results/publish", null, 200).get("published").asInt()).isZero();
        assertThat(post(admin, "/api/org/quizzes/" + quiz + "/results/publish", null, 200).get("published").asInt()).isEqualTo(1);
        assertThat(count("select count(*) from email_outbox where dedupe_key in (?, ?)", "result:" + att1, "result:" + att2)).isEqualTo(2);

        // another college, a student, nobody: 404 / 403 / 401
        get(b.admin().token(), list, 404);
        get(b.admin().token(), "/api/org/attempts/" + att1, 404);
        post(b.admin().token(), "/api/org/quizzes/" + quiz + "/results/publish", null, 404);
        get(b.admin().token(), "/api/org/quizzes/" + quiz + "/attempts/live", 404);
        get(s1.token(), list, 403);
        get(s1.token(), "/api/org/attempts/" + att1, 403);
        put(s1.token(), "/api/org/attempts/" + att1 + "/answers/" + qid + "/evaluation", Map.of("awardedMarks", 1), 403);
        post(s1.token(), "/api/org/quizzes/" + quiz + "/results/publish", null, 403);
        get(null, list, 401);
    }

    // ------------------------------------------------------------------ 9. old endpoints on the engine, lists and status

    @Test
    void theOldSubmitRunsThroughTheEngineAndReturnsTheSameShape() throws Exception {
        Member student = registerUser();
        long quiz = simple(adminToken, Map.of(), "Old1", "Old2");
        JsonNode questions = get(student.token(), "/api/question/?quizId=" + quiz, 200);
        assertThat(questions).hasSize(2);
        Map<String, String> answers = new HashMap<>();
        for (JsonNode q : questions) answers.put(q.get("quesId").asText(), "option2");   // option2 = Beta, the correct one
        JsonNode r = post(student.token(), "/api/quizResult/submit?quizId=" + quiz, answers, 200);
        assertThat(r.get("totalObtainedMarks").floatValue()).isEqualTo(10f);
        assertThat(r.get("userId").asLong()).isEqualTo(student.userId());
        long resultId = r.get("quizResId").asLong();
        assertThat(str("select status from quiz_attempt where legacy_result_id = ?", resultId)).isEqualTo("PUBLISHED");
        assertThat(count("select count(*) from quiz_attempt where quiz_id = ? and user_id = ?", quiz, student.userId())).isEqualTo(1);
        JsonNode list = get(student.token(), "/api/quizResult/?userId=" + student.userId(), 200);
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("quizResId").asLong()).isEqualTo(resultId);
        assertThat(get(student.token(), "/api/me/attempts", 200).get("items").get(0).at("/result/score").decimalValue()).isEqualByComparingTo("10");
        // a running engine attempt blocks the old page
        JsonNode running = start(student.token(), quiz, 200);
        assertThat(code(post(student.token(), "/api/quizResult/submit?quizId=" + quiz, answers, 409))).isEqualTo("ATTEMPT_IN_PROGRESS");
        submit(student.token(), running.get("id").asLong());
        assertThat(get(student.token(), "/api/quizResult/?userId=" + student.userId(), 200)).hasSize(2);
    }

    @Test
    void everyQuestionTypeCanStartAndPublicStatusShowsTheRunningAttempt() throws Exception {
        Member student = registerUser();
        long quiz = mixedQuiz(adminToken, Map.of("visibility", "PUBLIC"));
        String slug = str("select public_slug from quizzes where quiz_id = ?", quiz);
        String statusUrl = "/api/me/quizzes/" + slug + "/status";
        JsonNode before = get(student.token(), statusUrl, 200);
        assertThat(before.get("canStart").asBoolean()).isTrue();
        assertThat(before.path("blockedReason").isNull()).isTrue();
        assertThat(before.path("inProgressAttemptId").isNull()).isTrue();
        JsonNode a = start(student.token(), quiz, 200);
        JsonNode during = get(student.token(), statusUrl, 200);
        assertThat(during.get("inProgressAttemptId").asLong()).isEqualTo(a.get("id").asLong());
        assertThat(during.get("canStart").asBoolean()).isTrue();
        Set<String> seen = new HashSet<>();
        a.get("questions").forEach(q -> seen.add(q.get("type").asText()));
        assertThat(seen).containsExactlyInAnyOrder("SINGLE_CHOICE", "MULTIPLE_CHOICE", "TRUE_FALSE", "SHORT_ANSWER", "DESCRIPTIVE");
        submit(student.token(), a.get("id").asLong());
        assertThat(get(student.token(), statusUrl, 200).path("inProgressAttemptId").isNull()).isTrue();
        assertThat(code(post(student.token(), "/api/quizResult/submit?quizId=" + quiz, Map.of(), 409))).isEqualTo("REQUIRES_EXAM_ENGINE");
    }

    @Test
    void aQuizWithAttemptsCannotGoBackToDraft() throws Exception {
        Member student = registerUser();
        long quiz = simple(adminToken, Map.of(), "Q1");
        start(student.token(), quiz, 200);
        assertThat(code(post(adminToken, "/api/org/quizzes/" + quiz + "/unpublish", null, 409))).isEqualTo("QUIZ_HAS_ATTEMPTS");
        assertThat(str("select status from quizzes where quiz_id = ?", quiz)).isEqualTo("PUBLISHED");
    }
}
