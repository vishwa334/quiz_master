package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 14d: query counts of the hot paths, on the real PostgreSQL schema "it_test". Every statement the database is asked to prepare
 * on the request thread is counted (a batch of rows is one statement). Two kinds of check:
 * <ul>
 *   <li>lists must not grow with the number of rows (an N+1 shows up as a count that rises when the list gets longer);</li>
 *   <li>the exam calls (start, save, submit) must stay within a fixed budget.</li>
 * </ul>
 * A budget is the measured count with a little room; when a change pushes a path over its budget, look for the extra query before
 * raising the number.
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
class QueryCountIntegrationTest {

    static final String PW = "Passw0rd!2026";

    // ------------------------------------------------------------------ the counting data source

    static final ThreadLocal<List<String>> SEEN = ThreadLocal.withInitial(ArrayList::new);

    @TestConfiguration
    static class Counting {
        @Bean
        static BeanPostProcessor countingDataSource() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof DataSource ds) || Proxy.isProxyClass(bean.getClass())) return bean;
                    return Proxy.newProxyInstance(DataSource.class.getClassLoader(), new Class<?>[]{DataSource.class}, (p, m, a) -> {
                        Object r = call(ds, m, a);
                        if (m.getName().equals("getConnection") && r instanceof Connection c) return counting(c);
                        return r;
                    });
                }
            };
        }

        static Connection counting(Connection c) {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[]{Connection.class}, (p, m, a) -> {
                if ((m.getName().equals("prepareStatement") || m.getName().equals("prepareCall")) && a != null && a.length > 0 && a[0] instanceof String sql) {
                    SEEN.get().add(sql);
                }
                return call(c, m, a);
            });
        }

        static Object call(Object target, java.lang.reflect.Method m, Object[] a) throws Throwable {
            try {
                return m.invoke(target, a);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }

    // ------------------------------------------------------------------ plumbing

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    final AtomicInteger seq = new AtomicInteger();
    String adminToken;

    record Member(String token, long userId) {}

    @BeforeAll
    void createPlatformAdmin() throws Exception {
        String name = uniq("qadm");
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
        adminToken = login(name).get("jwtToken").asText();
    }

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

    JsonNode get(String tok, String url) throws Exception { return send(HttpMethod.GET, tok, url, null, 200); }
    JsonNode post(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.POST, tok, url, body, status); }

    JsonNode login(String user) throws Exception {
        return post(null, "/api/login", Map.of("username", user, "password", PW), 200);
    }

    /** Number of statements prepared on this thread while the call runs (the call must succeed). */
    int queries(HttpMethod method, String token, String url, Object body) throws Exception {
        SEEN.get().clear();
        send(method, token, url, body, 200);
        int n = SEEN.get().size();
        if (Boolean.getBoolean("qc.print")) {
            System.out.println("QC " + method + " " + url + " = " + n);
            for (String s : SEEN.get()) { String one = s.replaceAll("\\s+", " "); System.out.println("QCSQL " + one.substring(0, Math.min(150, one.length()))); }
        }
        SEEN.get().clear();
        return n;
    }

    int queriesGet(String token, String url) throws Exception {
        return queries(HttpMethod.GET, token, url, null);
    }

    Member newStudent() throws Exception {
        String user = uniq("stu");
        post(null, "/api/register", Map.of("firstName", "Stu", "lastName", "Dent", "username", user, "password", PW, "email", user + "@example.test"), 200);
        long userId = jdbc.queryForObject("select user_id from users where username = ?", Long.class, user);
        return new Member(login(user).get("jwtToken").asText(), userId);
    }

    long newCategory() throws Exception {
        return post(adminToken, "/api/admin/categories", Map.of("title", "Cat " + uniq("c")), 200).get("id").asLong();
    }

    /** A published quiz of the platform with 5 single-choice questions in the given category. */
    long newQuiz(Long categoryId) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("title", "Q " + uniq("q"), "description", "About", "durationMinutes", 30));
        if (categoryId != null) body.put("categoryId", categoryId);
        long id = post(adminToken, "/api/org/quizzes", body, 200).get("id").asLong();
        for (int i = 0; i < 5; i++) {
            post(adminToken, "/api/org/quizzes/" + id + "/questions/new", Map.of("type", "SINGLE_CHOICE", "content", "Q" + i,
                    "marks", new BigDecimal("2"), "negativeMarks", BigDecimal.ZERO,
                    "options", List.of(Map.of("text", "A", "correct", false), Map.of("text", "B", "correct", true), Map.of("text", "C", "correct", false))), 200);
        }
        post(adminToken, "/api/org/quizzes/" + id + "/publish", null, 200);
        return id;
    }

    // ------------------------------------------------------------------ lists do not grow with their rows

    @Test
    void theStudentExamListDoesNotGrowWithTheNumberOfQuizzes() throws Exception {
        Member s = newStudent();
        for (int i = 0; i < 2; i++) newQuiz(newCategory());
        queriesGet(s.token(), "/api/me/exams?limit=50"); // warm the caches of the first call
        int few = queriesGet(s.token(), "/api/me/exams?limit=50");
        for (int i = 0; i < 8; i++) newQuiz(newCategory());
        int many = queriesGet(s.token(), "/api/me/exams?limit=50");
        assertThat(many).as("queries with 10 quizzes in 10 categories vs 2").isEqualTo(few);
    }

    @Test
    void theStudentAttemptListDoesNotGrowWithTheNumberOfAttempts() throws Exception {
        Member s = newStudent();
        long q = newQuiz(newCategory());
        post(s.token(), "/api/attempts", Map.of("quizId", q), 200);
        queriesGet(s.token(), "/api/me/attempts?limit=50");
        int few = queriesGet(s.token(), "/api/me/attempts?limit=50");
        for (int i = 0; i < 4; i++) {
            long other = newQuiz(newCategory());
            post(s.token(), "/api/attempts", Map.of("quizId", other), 200);
        }
        int many = queriesGet(s.token(), "/api/me/attempts?limit=50");
        assertThat(many).isEqualTo(few);
    }

    @Test
    void theAdminListsDoNotGrowWithTheirRows() throws Exception {
        for (String url : List.of("/api/admin/users?limit=50", "/api/admin/emails?limit=50", "/api/admin/organisations?limit=50")) {
            queriesGet(adminToken, url);
        }
        Map<String, Integer> few = new HashMap<>();
        for (String url : List.of("/api/admin/users?limit=50", "/api/admin/emails?limit=50", "/api/admin/organisations?limit=50")) few.put(url, queriesGet(adminToken, url));
        for (int i = 0; i < 6; i++) newStudent();
        for (Map.Entry<String, Integer> e : few.entrySet()) {
            assertThat(queriesGet(adminToken, e.getKey())).as(e.getKey()).isEqualTo(e.getValue());
        }
    }

    @Test
    void aReportPageDoesNotGrowWithTheNumberOfQuizzes() throws Exception {
        Member s = newStudent();
        long first = newQuiz(newCategory());
        JsonNode a = post(s.token(), "/api/attempts", Map.of("quizId", first), 200);
        post(s.token(), "/api/attempts/" + a.get("id").asLong() + "/submit", null, 200);
        String url = "/api/reports/results-by-quiz?limit=50";
        queriesGet(adminToken, url);
        int few = queriesGet(adminToken, url);
        for (int i = 0; i < 4; i++) {
            long q = newQuiz(newCategory());
            JsonNode b = post(s.token(), "/api/attempts", Map.of("quizId", q), 200);
            post(s.token(), "/api/attempts/" + b.get("id").asLong() + "/submit", null, 200);
        }
        assertThat(queriesGet(adminToken, url)).isEqualTo(few);
        for (String r : List.of("results", "results-by-department", "results-by-teacher", "student-history", "attempts-integrity", "users", "emails", "payments", "earnings", "learning-content")) {
            assertThat(queriesGet(adminToken, "/api/reports/" + r + "?limit=50")).as(r).isLessThanOrEqualTo(5);
        }
    }

    // ------------------------------------------------------------------ the exam calls stay within a budget

    @Test
    void startSaveAndSubmitStayWithinTheirQueryBudget() throws Exception {
        Member s = newStudent();
        long q = newQuiz(newCategory());
        int start = queries(HttpMethod.POST, s.token(), "/api/attempts", Map.of("quizId", q));
        assertThat(start).as("start").isLessThanOrEqualTo(15);

        JsonNode a = post(s.token(), "/api/attempts", Map.of("quizId", q), 200); // resume
        long attempt = a.get("id").asLong();
        JsonNode first = a.get("questions").get(0);
        long optionId = first.get("options").get(0).get("id").asLong();
        Map<String, Object> answer = Map.of("selectedOptionIds", List.of(optionId), "visited", true);
        String saveUrl = "/api/attempts/" + attempt + "/answers/" + first.get("id").asLong();
        queries(HttpMethod.PUT, s.token(), saveUrl, answer);
        int save = queries(HttpMethod.PUT, s.token(), saveUrl, answer);
        assertThat(save).as("autosave").isLessThanOrEqualTo(6);

        int submit = queries(HttpMethod.POST, s.token(), "/api/attempts/" + attempt + "/submit", null);
        assertThat(submit).as("submit").isLessThanOrEqualTo(16);
        assertThat(queriesGet(s.token(), "/api/attempts/" + attempt + "/result-card")).as("result card").isLessThanOrEqualTo(9);
    }

    @Test
    void submitDoesNotGrowWithTheNumberOfQuestions() throws Exception {
        Member s = newStudent();
        long q = newQuiz(null);
        JsonNode a = post(s.token(), "/api/attempts", Map.of("quizId", q), 200);
        for (JsonNode question : a.get("questions")) {
            long opt = question.get("options").get(1).get("id").asLong();
            send(HttpMethod.PUT, s.token(), "/api/attempts/" + a.get("id").asLong() + "/answers/" + question.get("id").asLong(),
                    Map.of("selectedOptionIds", List.of(opt)), 200);
        }
        int five = queries(HttpMethod.POST, s.token(), "/api/attempts/" + a.get("id").asLong() + "/submit", null);

        long big = newQuiz(null);
        for (int i = 0; i < 15; i++) {
            post(adminToken, "/api/org/quizzes/" + big + "/unpublish", null, 200);
            post(adminToken, "/api/org/quizzes/" + big + "/questions/new", Map.of("type", "SINGLE_CHOICE", "content", "Extra" + i,
                    "marks", new BigDecimal("1"), "negativeMarks", BigDecimal.ZERO,
                    "options", List.of(Map.of("text", "A", "correct", true), Map.of("text", "B", "correct", false))), 200);
            post(adminToken, "/api/org/quizzes/" + big + "/publish", null, 200);
        }
        Member t = newStudent();
        JsonNode b = post(t.token(), "/api/attempts", Map.of("quizId", big), 200);
        for (JsonNode question : b.get("questions")) {
            long opt = question.get("options").get(0).get("id").asLong();
            send(HttpMethod.PUT, t.token(), "/api/attempts/" + b.get("id").asLong() + "/answers/" + question.get("id").asLong(),
                    Map.of("selectedOptionIds", List.of(opt)), 200);
        }
        int twenty = queries(HttpMethod.POST, t.token(), "/api/attempts/" + b.get("id").asLong() + "/submit", null);
        assertThat(twenty).as("submit of 20 questions vs 5").isEqualTo(five);
    }
}
