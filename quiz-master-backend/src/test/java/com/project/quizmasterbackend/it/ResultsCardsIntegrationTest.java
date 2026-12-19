package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 9 (piece 9b) end to end on the real PostgreSQL schema "it_test" with real JWTs: the grade and percentage frozen at publish, the grade
 * scale, result cards (JSON and PDF) and who may open them, answer review, certificates, the public verification page, the staff summary,
 * CSV and student history, and profile photo and college logo uploads.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username=",
        "app.public-base-url=https://quiz.example",
        "app.public.verify-rate-per-minute=100000"
})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ResultsCardsIntegrationTest {

    static final String PW = "Passw0rd!2026";
    static final String CODE_RESULT = "QM-[2-9A-HJKMNP-TV-Z]{4}-[2-9A-HJKMNP-TV-Z]{4}";
    static final String CODE_CERT = "QC-[2-9A-HJKMNP-TV-Z]{4}-[2-9A-HJKMNP-TV-Z]{4}";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired RoleRepository roles;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    final AtomicInteger seq = new AtomicInteger();
    String adminToken;

    record Person(String username, String token) {}
    record College(long id, Person admin) {}
    record Member(String token, long userId, String email, String username) {}

    /** One college with two departments, a teacher and a student in each, and one quiz both students took (10 marks, 8 to pass). */
    record Setup(College college, long d1, long d2, Member t1, Member t2, Member s1, Member s2, long quiz, long a1, long a2) {
        String admin() {
            return college.admin().token();
        }
    }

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

    MockHttpServletResponse raw(HttpMethod method, String token, String url, Object body) throws Exception {
        MockHttpServletRequestBuilder b = request(method, url);
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (body != null) b.contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json.writeValueAsString(body));
        return mvc.perform(b).andReturn().getResponse();
    }

    JsonNode send(HttpMethod method, String token, String url, Object body, int expected) throws Exception {
        MockHttpServletResponse res = raw(method, token, url, body);
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as("%s %s -> %s", method, url, text).isEqualTo(expected);
        return text.isBlank() ? json.createObjectNode() : json.readTree(text);
    }

    JsonNode get(String tok, String url, int status) throws Exception { return send(HttpMethod.GET, tok, url, null, status); }
    JsonNode post(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.POST, tok, url, body, status); }
    JsonNode put(String tok, String url, Object body, int status) throws Exception { return send(HttpMethod.PUT, tok, url, body, status); }
    JsonNode delete(String tok, String url, int status) throws Exception { return send(HttpMethod.DELETE, tok, url, null, status); }

    /** A PDF download: checks the status, the type and the %PDF header, and returns the bytes (null when a non-200 status was expected). */
    byte[] pdf(String token, String url, int expected) throws Exception {
        MockHttpServletResponse res = raw(HttpMethod.GET, token, url, null);
        assertThat(res.getStatus()).as("GET %s -> %s", url, res.getContentAsString()).isEqualTo(expected);
        if (expected != 200) return null;
        assertThat(res.getContentType()).isEqualTo("application/pdf");
        assertThat(res.getHeader("Content-Disposition")).contains(".pdf");
        assertThat(res.getHeader("Cache-Control")).contains("no-store");
        byte[] bytes = res.getContentAsByteArray();
        assertThat(new String(bytes, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        return bytes;
    }

    static String pdfText(byte[] pdf) throws IOException {
        PdfReader r = new PdfReader(pdf);
        try {
            StringBuilder b = new StringBuilder();
            PdfTextExtractor x = new PdfTextExtractor(r);
            for (int p = 1; p <= r.getNumberOfPages(); p++) b.append(x.getTextFromPage(p)).append('\n');
            return b.toString();
        } finally {
            r.close();
        }
    }

    static int pdfPages(byte[] pdf) throws IOException {
        PdfReader r = new PdfReader(pdf);
        try {
            return r.getNumberOfPages();
        } finally {
            r.close();
        }
    }

    MockHttpServletResponse upload(HttpMethod method, String token, String url, String type, byte[] bytes) throws Exception {
        MockHttpServletRequestBuilder b = multipart(method, url).file(new MockMultipartFile("file", "image", type, bytes));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return mvc.perform(b).andReturn().getResponse();
    }

    JsonNode uploadOk(HttpMethod method, String token, String url) throws Exception {
        MockHttpServletResponse res = upload(method, token, url, "image/png", png(40, 50));
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(200);
        return json.readTree(res.getContentAsString(StandardCharsets.UTF_8));
    }

    static byte[] png(int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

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
        JsonNode created = post(adminToken, "/api/admin/organisations", Map.of("name", "Results College " + uniq("n"),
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

    Member memberNamed(College c, String role, String firstName, Long... depts) throws Exception {
        String user = uniq(role.toLowerCase().substring(0, 3));
        Map<String, Object> body = new HashMap<>(Map.of("firstName", firstName, "lastName", "Ber", "email", user + "@example.test",
                "username", user, "role", role, "departmentIds", List.of(depts)));
        if (role.equals("STUDENT")) body.put("registrationNo", "R" + uniq("r"));
        JsonNode r = post(c.admin().token(), "/api/org/members", body, 200);
        String temp = r.get("temporaryPassword").asText();
        String t = login(user, temp).get("jwtToken").asText();
        post(t, "/api/me/password", Map.of("currentPassword", temp, "newPassword", PW), 204);
        long userId = jdbc.queryForObject("select user_id from users where username = ?", Long.class, user);
        return new Member(login(user, PW).get("jwtToken").asText(), userId, user + "@example.test", user);
    }

    Member memberIn(College c, String role, Long... depts) throws Exception {
        return memberNamed(c, role, "Mem", depts);
    }

    Member registerUser() throws Exception {
        String user = uniq("stu");
        post(null, "/api/register", Map.of("firstName", "Stu", "lastName", "Dent", "username", user, "password", PW, "email", user + "@example.test"), 200);
        long userId = jdbc.queryForObject("select user_id from users where username = ?", Long.class, user);
        return new Member(login(user, PW).get("jwtToken").asText(), userId, user + "@example.test", user);
    }

    static Map<String, Object> opt(String text, boolean correct) {
        return Map.of("text", text, "correct", correct);
    }

    static Map<String, Object> sc(String text, String marks) {
        return Map.of("type", "SINGLE_CHOICE", "content", text, "marks", new BigDecimal(marks), "explanation", "Because Beta",
                "options", List.of(opt("Alpha", false), opt("Beta", true), opt("Gamma", false)));
    }

    static Map<String, Object> essay(String text, String marks) {
        return Map.of("type", "DESCRIPTIVE", "content", text, "marks", new BigDecimal(marks));
    }

    /** A published quiz of the token's organisation, assigned to the departments when given. */
    long quiz(String token, List<Long> depts, Map<String, Object> settings, List<Map<String, Object>> questions) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("title", "Results " + uniq("q"), "description", "About", "durationMinutes", 30));
        body.putAll(settings);
        long id = post(token, "/api/org/quizzes", body, 200).get("id").asLong();
        for (Map<String, Object> q : questions) post(token, "/api/org/quizzes/" + id + "/questions/new", q, 200);
        if (depts != null) post(token, "/api/org/quizzes/" + id + "/assignments", Map.of("departmentIds", depts), 200);
        post(token, "/api/org/quizzes/" + id + "/publish", null, 200);
        return id;
    }

    /** Two 5-mark single-choice questions R1 and R2. */
    List<Map<String, Object>> two() {
        return List.of(sc("R1", "5"), sc("R2", "5"));
    }

    static JsonNode question(JsonNode attempt, String text) {
        for (JsonNode q : attempt.get("questions")) if (q.get("text").asText().equals(text)) return q;
        throw new AssertionError("no question " + text);
    }

    static long optionId(JsonNode q, String text) {
        for (JsonNode o : q.get("options")) if (o.get("text").asText().equals(text)) return o.get("id").asLong();
        throw new AssertionError("no option " + text);
    }

    /** Takes the R1/R2 quiz: the first 'correct' questions right, the rest wrong; submits and returns the attempt id. */
    long take(Member s, long quiz, int correct) throws Exception {
        JsonNode a = post(s.token(), "/api/attempts", Map.of("quizId", quiz), 200);
        long id = a.get("id").asLong();
        String[] texts = {"R1", "R2"};
        for (int i = 0; i < texts.length; i++) {
            JsonNode q = question(a, texts[i]);
            put(s.token(), "/api/attempts/" + id + "/answers/" + q.get("id").asLong(),
                    Map.of("selectedOptionIds", List.of(optionId(q, i < correct ? "Beta" : "Alpha"))), 200);
        }
        post(s.token(), "/api/attempts/" + id + "/submit", null, 200);
        return id;
    }

    Setup setup() throws Exception {
        College a = newCollege();
        long d1 = newDept(a), d2 = newDept(a);
        Member t1 = memberIn(a, "TEACHER", d1), t2 = memberIn(a, "TEACHER", d2);
        Member s1 = memberIn(a, "STUDENT", d1), s2 = memberIn(a, "STUDENT", d2);
        long quiz = quiz(a.admin().token(), List.of(d1, d2), Map.of("passMarks", 8), two());
        long a1 = take(s1, quiz, 2), a2 = take(s2, quiz, 1);
        return new Setup(a, d1, d2, t1, t2, s1, s2, quiz, a1, a2);
    }

    // ------------------------------------------------------------------ 1. grade and percentage frozen at publish

    @Test
    void percentageGradeAndCodeAreStampedAtPublishAndAScaleChangeNeverTouchesThem() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member s1 = memberIn(a, "STUDENT", d), s2 = memberIn(a, "STUDENT", d), s3 = memberIn(a, "STUDENT", d);
        String admin = a.admin().token();

        // the platform default scale applies until the college sets its own
        JsonNode mine = get(admin, "/api/org/grade-scale", 200);
        assertThat(mine.get("usingDefault").asBoolean()).isTrue();
        assertThat(mine.get("bands")).hasSize(6);
        assertThat(mine.at("/bands/0/grade").asText()).isEqualTo("A+");

        put(admin, "/api/org/grade-scale", Map.of("bands", List.of(
                Map.of("grade", "Gold", "minPercent", 75), Map.of("grade", "Silv", "minPercent", 40), Map.of("grade", "None", "minPercent", 0))), 200);
        JsonNode custom = get(admin, "/api/org/grade-scale", 200);
        assertThat(custom.get("usingDefault").asBoolean()).isFalse();
        assertThat(custom.get("updatedBy").isNull()).isFalse();

        long quiz = quiz(admin, List.of(d), Map.of("passMarks", 5), two());
        long a1 = take(s1, quiz, 2), a2 = take(s2, quiz, 1), a3 = take(s3, quiz, 0);
        assertThat(str("select grade from quiz_attempt where id = ?", a1)).isEqualTo("Gold");
        assertThat(str("select grade from quiz_attempt where id = ?", a2)).isEqualTo("Silv");
        assertThat(str("select grade from quiz_attempt where id = ?", a3)).isEqualTo("None");
        assertThat(str("select percentage::text from quiz_attempt where id = ?", a2)).isEqualTo("50.00");
        assertThat(str("select verification_code from quiz_attempt where id = ?", a1)).matches(CODE_RESULT);
        assertThat(count("select count(distinct verification_code) from quiz_attempt where id in (?, ?, ?)", a1, a2, a3)).isEqualTo(3);

        // the college changes its scale afterwards: the published results keep what was stamped
        put(admin, "/api/org/grade-scale", Map.of("bands", List.of(Map.of("grade", "X", "minPercent", 99), Map.of("grade", "Y", "minPercent", 0))), 200);
        assertThat(get(s2.token(), "/api/attempts/" + a2 + "/result-card", 200).at("/score/grade").asText()).isEqualTo("Silv");
        assertThat(str("select grade from quiz_attempt where id = ?", a1)).isEqualTo("Gold");
        assertThat(get(s1.token(), "/api/me/attempts", 200).at("/items/0/grade").asText()).isEqualTo("Gold");
        // a new attempt after the change gets the new scale
        long quiz2 = quiz(admin, List.of(d), Map.of(), two());
        long b1 = take(s1, quiz2, 2);
        assertThat(str("select grade from quiz_attempt where id = ?", b1)).isEqualTo("X");

        // reset goes back to the platform default; both changes are audited
        JsonNode reset = delete(admin, "/api/org/grade-scale", 200);
        assertThat(reset.get("usingDefault").asBoolean()).isTrue();
        assertThat(count("select count(*) from audit_log where action = 'GRADE_SCALE_UPDATED' and organisation_id = ?", a.id())).isEqualTo(2);
        assertThat(count("select count(*) from audit_log where action = 'GRADE_SCALE_RESET' and organisation_id = ?", a.id())).isEqualTo(1);
        long quiz3 = quiz(admin, List.of(d), Map.of(), two());
        assertThat(str("select grade from quiz_attempt where id = ?", take(s3, quiz3, 2))).isEqualTo("A+");
    }

    @Test
    void gradeScaleValidationAndWhoMayChangeIt() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member teacher = memberIn(a, "TEACHER", d), student = memberIn(a, "STUDENT", d);
        String admin = a.admin().token();

        JsonNode bad = put(admin, "/api/org/grade-scale", Map.of("bands", List.of(
                Map.of("grade", "A", "minPercent", 90), Map.of("grade", "A", "minPercent", 95), Map.of("grade", "TOOLONG", "minPercent", 10))), 400);
        assertThat(code(bad)).isEqualTo("VALIDATION_FAILED");
        assertThat(bad.toString()).contains("bands[1].grade").contains("bands[1].minPercent").contains("bands[2].grade").contains("bands[2].minPercent");
        put(admin, "/api/org/grade-scale", Map.of("bands", List.of()), 400);
        put(admin, "/api/org/grade-scale", Map.of("bands", List.of(Map.of("grade", "A", "minPercent", 50))), 400); // last band must start at 0
        put(admin, "/api/org/grade-scale", "{\"bands\": null}", 400);
        assertThat(get(admin, "/api/org/grade-scale", 200).get("usingDefault").asBoolean()).isTrue(); // nothing was saved

        for (String tok : new String[]{teacher.token(), student.token()}) {
            get(tok, "/api/org/grade-scale", 403);
            put(tok, "/api/org/grade-scale", Map.of("bands", List.of(Map.of("grade", "P", "minPercent", 0))), 403);
            delete(tok, "/api/org/grade-scale", 403);
        }
        get(null, "/api/org/grade-scale", 401);
        // the platform default is the platform admin's alone
        get(admin, "/api/admin/grade-scale/default", 403);
        put(admin, "/api/admin/grade-scale/default", Map.of("bands", List.of(Map.of("grade", "P", "minPercent", 0))), 403);
        JsonNode def = get(adminToken, "/api/admin/grade-scale/default", 200);
        assertThat(def.get("bands")).hasSize(6);
        put(adminToken, "/api/admin/grade-scale/default", Map.of("bands", def.get("bands")), 200);   // same content back, still audited
        assertThat(count("select count(*) from audit_log where action = 'GRADE_SCALE_UPDATED' and organisation_id is null")).isGreaterThanOrEqualTo(1);
    }

    // ------------------------------------------------------------------ 2. result card JSON and PDF, and who may open them

    @Test
    void theResultCardCarriesTheBrandingTheStudentAndTheScore() throws Exception {
        Setup s = setup();
        String admin = s.admin();
        JsonNode plain = get(s.s1().token(), "/api/attempts/" + s.a1() + "/result-card", 200);
        assertThat(plain.get("state").asText()).isEqualTo("PUBLISHED");
        assertThat(plain.at("/branding/type").asText()).isEqualTo("COLLEGE");
        assertThat(plain.at("/branding/name").asText()).startsWith("Results College");
        assertThat(plain.at("/branding/logoUrl").isNull()).as("no logo uploaded yet: the web app shows the Quiz Master logo").isTrue();
        assertThat(plain.at("/student/photoUrl").isNull()).isTrue();
        assertThat(plain.at("/student/name").asText()).isEqualTo("Mem Ber");
        assertThat(plain.at("/student/registrationNo").asText()).startsWith("R");
        assertThat(plain.at("/student/departments")).hasSize(1);
        assertThat(plain.at("/student/organisation").asText()).startsWith("Results College");
        assertThat(plain.at("/exam/attemptNo").asInt()).isEqualTo(1);
        assertThat(plain.at("/score/maxScore").decimalValue()).isEqualByComparingTo("10");
        assertThat(plain.at("/score/obtained").decimalValue()).isEqualByComparingTo("10");
        assertThat(plain.at("/score/percentage").decimalValue()).isEqualByComparingTo("100");
        assertThat(plain.at("/score/grade").asText()).isEqualTo("A+");
        assertThat(plain.at("/score/passed").asBoolean()).isTrue();
        assertThat(plain.at("/score/passMarks").decimalValue()).isEqualByComparingTo("8");
        assertThat(plain.at("/score/correct").asInt()).isEqualTo(2);
        assertThat(plain.at("/score/byType/0/type").asText()).isEqualTo("SINGLE_CHOICE");
        assertThat(plain.get("verificationCode").asText()).matches(CODE_RESULT);
        assertThat(plain.get("verifyUrl").asText()).startsWith("https://quiz.example").endsWith(plain.get("verificationCode").asText());
        assertThat(plain.toString()).doesNotContain("password").doesNotContain("\"email\"").doesNotContain(s.s1().email());

        // the failing student sees Fail and her own numbers
        JsonNode weak = get(s.s2().token(), "/api/attempts/" + s.a2() + "/result-card", 200);
        assertThat(weak.at("/score/passed").asBoolean()).isFalse();
        assertThat(weak.at("/score/percentage").decimalValue()).isEqualByComparingTo("50");
        assertThat(weak.at("/score/grade").asText()).isEqualTo("D");

        // photo and college logo show on the card
        JsonNode photo = uploadOk(HttpMethod.PUT, s.s1().token(), "/api/me/photo");
        JsonNode logo = uploadOk(HttpMethod.PUT, admin, "/api/org/logo");
        JsonNode branded = get(s.s1().token(), "/api/attempts/" + s.a1() + "/result-card", 200);
        assertThat(branded.at("/student/photoUrl").asText()).isEqualTo(photo.get("url").asText()).contains("/api/public/media/");
        assertThat(branded.at("/branding/logoUrl").asText()).isEqualTo(logo.get("url").asText()).contains("/api/public/media/");
        MockHttpServletResponse image = raw(HttpMethod.GET, null, branded.at("/branding/logoUrl").asText(), null);
        assertThat(image.getStatus()).isEqualTo(200);
        assertThat(image.getContentType()).isEqualTo("image/png");

        // the card is a one-page PDF with the code and the details
        byte[] pdf = pdf(s.s1().token(), "/api/attempts/" + s.a1() + "/result-card.pdf", 200);
        String t = pdfText(pdf);
        assertThat(t).contains(plain.get("verificationCode").asText()).contains("Mem Ber").contains(plain.at("/student/registrationNo").asText()).contains("Results College");
        assertThat(pdfPages(pdf)).isEqualTo(1);
    }

    @Test
    void whoMayOpenAResultCardAndItsPdf() throws Exception {
        Setup s = setup();
        College other = newCollege();
        long od = newDept(other);
        Member outsider = memberIn(other, "STUDENT", od);
        Member platformStudent = registerUser();
        String card1 = "/api/attempts/" + s.a1() + "/result-card", card2 = "/api/attempts/" + s.a2() + "/result-card";

        // students: only their own
        get(s.s1().token(), card1, 200);
        get(s.s1().token(), card2, 404);
        get(s.s2().token(), card1, 404);
        get(outsider.token(), card1, 404);
        get(platformStudent.token(), card1, 404);
        pdf(s.s1().token(), card1 + ".pdf", 200);
        pdf(s.s1().token(), card2 + ".pdf", 404);
        pdf(outsider.token(), card1 + ".pdf", 404);
        // teachers: their departments only
        get(s.t1().token(), card1, 200);
        get(s.t1().token(), card2, 404);
        get(s.t2().token(), card2, 200);
        get(s.t2().token(), card1, 404);
        pdf(s.t1().token(), card1 + ".pdf", 200);
        pdf(s.t1().token(), card2 + ".pdf", 404);
        // the college admin: everything of the college
        get(s.admin(), card1, 200);
        get(s.admin(), card2, 200);
        pdf(s.admin(), card2 + ".pdf", 200);
        // another college's admin, the platform admin (the quiz is not the platform's), nobody: 404 / 404 / 401
        get(other.admin().token(), card1, 404);
        pdf(other.admin().token(), card1 + ".pdf", 404);
        get(adminToken, card1, 404);
        get(null, card1, 401);
        pdf(null, card1 + ".pdf", 401);
        get(s.s1().token(), "/api/attempts/987654321/result-card", 404);
    }

    @Test
    void anUnpublishedResultIsPreviewedForStaffAndHiddenFromTheStudent() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member student = memberIn(a, "STUDENT", d), other = memberIn(a, "STUDENT", d);
        String admin = a.admin().token();
        long held = quiz(admin, List.of(d), Map.of("holdResults", true, "passMarks", 5), two());
        long id = take(student, held, 2);
        assertThat(str("select status from quiz_attempt where id = ?", id)).isEqualTo("EVALUATED");
        assertThat(str("select verification_code from quiz_attempt where id = ?", id)).isNull();
        assertThat(str("select percentage::text from quiz_attempt where id = ?", id)).isNull();

        String url = "/api/attempts/" + id;
        assertThat(code(get(student.token(), url + "/result-card", 409))).isEqualTo("RESULT_NOT_PUBLISHED");
        assertThat(code(get(student.token(), url + "/review", 409))).isEqualTo("RESULT_NOT_PUBLISHED");
        pdf(student.token(), url + "/result-card.pdf", 409);
        get(other.token(), url + "/result-card", 404);
        // staff see a preview without the code
        JsonNode preview = get(admin, url + "/result-card", 200);
        assertThat(preview.get("state").asText()).isEqualTo("PREVIEW");
        assertThat(preview.get("verificationCode").isNull()).isTrue();
        assertThat(preview.get("verifyUrl").isNull()).isTrue();
        assertThat(preview.at("/score/percentage").decimalValue()).isEqualByComparingTo("100");
        assertThat(pdfText(pdf(admin, url + "/result-card.pdf", 200))).contains("PREVIEW").doesNotContain("QM-");
        assertThat(code(post(admin, "/api/org/attempts/" + id + "/certificate", null, 409))).isEqualTo("ATTEMPT_NOT_PUBLISHED");
        // the staff list shows no code or grade before publish
        JsonNode row = get(admin, "/api/org/quizzes/" + held + "/attempts", 200).at("/items/0");
        assertThat(row.path("verificationCode").isNull()).isTrue();
        assertThat(row.path("grade").isNull()).isTrue();

        // publish: the code, grade and percentage appear for the student
        post(admin, "/api/org/quizzes/" + held + "/results/publish", null, 200);
        JsonNode card = get(student.token(), url + "/result-card", 200);
        assertThat(card.get("state").asText()).isEqualTo("PUBLISHED");
        assertThat(card.get("verificationCode").asText()).matches(CODE_RESULT);
        assertThat(get(admin, "/api/org/quizzes/" + held + "/attempts", 200).at("/items/0/verificationCode").asText()).isEqualTo(card.get("verificationCode").asText());

        // a written answer still waiting for the evaluator: not even staff get a card yet
        long essayQuiz = quiz(admin, List.of(d), Map.of(), List.of(essay("Explain", "10")));
        JsonNode ea = post(other.token(), "/api/attempts", Map.of("quizId", essayQuiz), 200);
        long eaId = ea.get("id").asLong();
        put(other.token(), "/api/attempts/" + eaId + "/answers/" + ea.at("/questions/0/id").asLong(), Map.of("textAnswer", "text"), 200);
        post(other.token(), "/api/attempts/" + eaId + "/submit", null, 200);
        assertThat(code(get(admin, "/api/attempts/" + eaId + "/result-card", 409))).isEqualTo("RESULT_NOT_READY");
        assertThat(code(get(other.token(), "/api/attempts/" + eaId + "/result-card", 409))).isEqualTo("RESULT_NOT_PUBLISHED");
    }

    @Test
    void anIndividualCreatorsCardAndTheOldSubmitPathBothWork() throws Exception {
        // creator workspace
        String user = uniq("cre");
        post(null, "/api/register", Map.of("firstName", "Cre", "lastName", "Ator", "username", user, "password", PW, "email", user + "@example.test"), 200);
        String t = login(user, PW).get("jwtToken").asText();
        JsonNode created = post(t, "/api/me/creator", Map.of("displayName", "Creator " + user, "slug", "r-" + run + seq.incrementAndGet()), 200);
        String creator = created.get("jwtToken").asText();
        Member student = registerUser();
        long quiz = quiz(creator, null, Map.of("visibility", "PUBLIC", "passMarks", 5), two());
        long id = take(student, quiz, 2);
        JsonNode card = get(student.token(), "/api/attempts/" + id + "/result-card", 200);
        assertThat(card.at("/branding/type").asText()).isEqualTo("INDIVIDUAL");
        assertThat(card.at("/branding/logoUrl").isNull()).isTrue();
        assertThat(card.at("/branding/name").asText()).contains("Creator");
        assertThat(card.at("/student/registrationNo").isNull()).isTrue();
        assertThat(card.at("/student/departments")).isEmpty();
        assertThat(pdfText(pdf(student.token(), "/api/attempts/" + id + "/result-card.pdf", 200))).contains(card.get("verificationCode").asText());
        get(creator, "/api/attempts/" + id + "/result-card", 200);
        get(adminToken, "/api/attempts/" + id + "/result-card", 404);

        // the platform's own quiz through the old submit endpoint is stamped like any other
        Member s2 = registerUser();
        long old = quiz(adminToken, null, Map.of(), List.of(sc("O1", "5")));
        JsonNode questions = get(s2.token(), "/api/question/?quizId=" + old, 200);
        Map<String, String> answers = new HashMap<>();
        for (JsonNode q : questions) answers.put(q.get("quesId").asText(), "option2");
        JsonNode r = post(s2.token(), "/api/quizResult/submit?quizId=" + old, answers, 200);
        long attemptId = jdbc.queryForObject("select id from quiz_attempt where legacy_result_id = ?", Long.class, r.get("quizResId").asLong());
        assertThat(str("select verification_code from quiz_attempt where id = ?", attemptId)).matches(CODE_RESULT);
        JsonNode oldCard = get(s2.token(), "/api/attempts/" + attemptId + "/result-card", 200);
        assertThat(oldCard.at("/branding/type").asText()).isEqualTo("PLATFORM");
        assertThat(oldCard.at("/score/grade").asText()).isEqualTo("A+");
        get(adminToken, "/api/attempts/" + attemptId + "/result-card", 200);
        JsonNode mineList = get(s2.token(), "/api/me/attempts", 200).at("/items/0");
        assertThat(mineList.get("verificationCode").asText()).matches(CODE_RESULT);
        assertThat(mineList.get("percentage").decimalValue()).isEqualByComparingTo("100");
    }

    @Test
    void quizzesThatHideGradesNeverShowThemAnywhere() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member student = memberIn(a, "STUDENT", d);
        String admin = a.admin().token();
        long quiz = quiz(admin, List.of(d), Map.of("showGrades", false), two());
        long id = take(student, quiz, 2);
        assertThat(str("select grade from quiz_attempt where id = ?", id)).as("stored, but never shown").isEqualTo("A+");
        JsonNode card = get(student.token(), "/api/attempts/" + id + "/result-card", 200);
        assertThat(card.get("showGrades").asBoolean()).isFalse();
        assertThat(card.at("/score/grade").isNull()).isTrue();
        assertThat(card.at("/score/percentage").decimalValue()).isEqualByComparingTo("100");
        assertThat(pdfText(pdf(student.token(), "/api/attempts/" + id + "/result-card.pdf", 200))).doesNotContain("Grade");
        assertThat(get(student.token(), "/api/me/attempts", 200).at("/items/0/grade").isNull()).isTrue();
        assertThat(get(admin, "/api/org/quizzes/" + quiz + "/attempts", 200).at("/items/0/grade").isNull()).isTrue();
        assertThat(get(admin, "/api/org/quizzes/" + quiz + "/results/summary", 200).get("gradeDistribution").isNull()).isTrue();
        String csv = new String(raw(HttpMethod.GET, admin, "/api/org/quizzes/" + quiz + "/results.csv", null).getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv.lines().findFirst().orElse("")).doesNotContain("Grade");
        assertThat(csv).doesNotContain(",A+,");
        assertThat(get(null, "/api/public/verify/" + card.get("verificationCode").asText(), 200).has("grade")).isFalse();
        // the quiz setting round trips and is copied by duplicate
        assertThat(get(admin, "/api/org/quizzes/" + quiz, 200).get("showGrades").asBoolean()).isFalse();
        assertThat(post(admin, "/api/org/quizzes/" + quiz + "/duplicate", null, 200).get("showGrades").asBoolean()).isFalse();
    }

    // ------------------------------------------------------------------ 3. answer review

    @Test
    void reviewShowsWhatTheQuizOwnerAllowsAndNothingBeforePublish() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member student = memberIn(a, "STUDENT", d), other = memberIn(a, "STUDENT", d);
        String admin = a.admin().token();
        long full = quiz(admin, List.of(d), Map.of("reviewMode", "FULL"), two());
        long mine = quiz(admin, List.of(d), Map.of("reviewMode", "MY_ANSWERS"), two());
        long score = quiz(admin, List.of(d), Map.of("reviewMode", "SCORE_ONLY"), two());
        long f = take(student, full, 1), m = take(student, mine, 1), o = take(student, score, 1);
        assertThat(get(admin, "/api/org/quizzes/" + full, 200).get("reviewMode").asText()).isEqualTo("FULL");

        JsonNode fullView = get(student.token(), "/api/attempts/" + f + "/review", 200);
        assertThat(fullView.get("reviewMode").asText()).isEqualTo("FULL");
        assertThat(fullView.get("questions")).hasSize(2);
        JsonNode q1 = fullView.at("/questions/0");
        assertThat(q1.get("correct").asBoolean()).isTrue();
        assertThat(q1.get("explanation").asText()).isEqualTo("Because Beta");
        assertThat(q1.get("marksAwarded").decimalValue()).isEqualByComparingTo("5");
        assertThat(q1.toString()).contains("\"correct\":true").contains("\"correct\":false");
        JsonNode q2 = fullView.at("/questions/1");
        assertThat(q2.get("correct").asBoolean()).isFalse();
        assertThat(q2.get("marksAwarded").decimalValue()).isEqualByComparingTo("0");
        boolean pickedAlpha = false;
        for (JsonNode op : q2.get("options")) if (op.get("text").asText().equals("Alpha")) pickedAlpha = op.get("selected").asBoolean();
        assertThat(pickedAlpha).isTrue();

        JsonNode own = get(student.token(), "/api/attempts/" + m + "/review", 200);
        String ownText = own.toString();
        assertThat(own.get("reviewMode").asText()).isEqualTo("MY_ANSWERS");
        assertThat(ownText).contains("\"selected\":true").contains("Alpha").doesNotContain("\"correct\"").doesNotContain("acceptedAnswers")
                .doesNotContain("explanation").doesNotContain("Because Beta");
        assertThat(own.at("/questions/0/marksAwarded").decimalValue()).isEqualByComparingTo("5");

        assertThat(code(get(student.token(), "/api/attempts/" + o + "/review", 409))).isEqualTo("REVIEW_NOT_AVAILABLE");
        // only the student's own published attempt; staff use the attempt detail screens, not this one
        get(other.token(), "/api/attempts/" + f + "/review", 404);
        get(admin, "/api/attempts/" + f + "/review", 404);
        get(null, "/api/attempts/" + f + "/review", 401);
    }

    // ------------------------------------------------------------------ 4. certificates

    @Test
    void certificatesAreIssuedByStaffRevokedWithAReasonAndVerifiedPublicly() throws Exception {
        Setup s = setup();
        String admin = s.admin();
        String cert1 = "/api/org/attempts/" + s.a1() + "/certificate", cert2 = "/api/org/attempts/" + s.a2() + "/certificate";

        // eligibility: published and passed
        assertThat(code(post(admin, cert2, null, 409))).isEqualTo("NOT_PASSED");
        post(s.s1().token(), cert1, null, 403);
        post(s.t2().token(), cert1, null, 404);                 // another department's student
        post(null, cert1, null, 401);
        post(admin, "/api/org/attempts/987654321/certificate", null, 404);
        assertThat(get(s.s1().token(), "/api/me/certificates", 200).get("items")).isEmpty();

        JsonNode issued = post(s.t1().token(), cert1, null, 200);
        long id = issued.get("id").asLong();
        String certCode = issued.get("verificationCode").asText();
        assertThat(issued.get("status").asText()).isEqualTo("ISSUED");
        assertThat(certCode).matches(CODE_CERT);
        assertThat(issued.get("verifyUrl").asText()).startsWith("https://quiz.example").endsWith(certCode);
        assertThat(issued.get("studentName").asText()).isEqualTo("Mem Ber");
        assertThat(code(post(admin, cert1, null, 409))).isEqualTo("ALREADY_ISSUED");
        assertThat(count("select count(*) from certificate where attempt_id = ?", s.a1())).isEqualTo(1);
        assertThat(count("select count(*) from email_outbox where dedupe_key = ? and template = 'certificate-issued' and to_address = ?", "cert:" + id, s.s1().email())).isEqualTo(1);
        assertThat(str("select body_html from email_outbox where dedupe_key = ?", "cert:" + id)).contains(certCode).contains("https://quiz.example/certificates");
        assertThat(count("select count(*) from audit_log where action = 'CERTIFICATE_ISSUED' and target_id = ?", id)).isEqualTo(1);

        // the student's list shows it without staff-only fields; the result list shows the certificate id
        JsonNode mine = get(s.s1().token(), "/api/me/certificates", 200).get("items");
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).get("verificationCode").asText()).isEqualTo(certCode);
        assertThat(mine.get(0).has("revokeReason")).isFalse();
        assertThat(mine.get(0).has("studentName")).isFalse();
        assertThat(get(s.s1().token(), "/api/me/attempts", 200).at("/items/0/certificateId").asLong()).isEqualTo(id);
        assertThat(get(admin, "/api/org/quizzes/" + s.quiz() + "/attempts", 200).toString()).contains("\"certificateId\":" + id);
        assertThat(get(s.s2().token(), "/api/me/certificates", 200).get("items")).isEmpty();

        // the certificate PDF: the student's own and staff in scope
        String pdfUrl = "/api/certificates/" + id + ".pdf";
        String text = pdfText(pdf(s.s1().token(), pdfUrl, 200));
        assertThat(text).contains(certCode).contains("Mem Ber").doesNotContain("REVOKED");
        pdf(s.t1().token(), pdfUrl, 200);
        pdf(admin, pdfUrl, 200);
        pdf(s.s2().token(), pdfUrl, 404);
        pdf(s.t2().token(), pdfUrl, 404);
        pdf(newCollege().admin().token(), pdfUrl, 404);
        pdf(null, pdfUrl, 401);
        pdf(admin, "/api/certificates/987654321.pdf", 404);

        // public check
        JsonNode ok = get(null, "/api/public/verify/" + certCode, 200);
        assertThat(ok.get("kind").asText()).isEqualTo("CERTIFICATE");
        assertThat(ok.get("status").asText()).isEqualTo("VALID");

        // revoke: a reason is needed, staff only, once
        String revoke = "/api/org/certificates/" + id + "/revoke";
        assertThat(code(post(admin, revoke, Map.of(), 400))).isEqualTo("VALIDATION_FAILED");
        post(admin, revoke, Map.of("reason", "   "), 400);
        post(admin, revoke, Map.of("reason", "x".repeat(501)), 400);
        post(s.s1().token(), revoke, Map.of("reason", "no"), 403);
        post(s.t2().token(), revoke, Map.of("reason", "no"), 404);
        post(newCollege().admin().token(), revoke, Map.of("reason", "no"), 404);
        JsonNode revoked = post(s.t1().token(), revoke, Map.of("reason", "Marks were entered wrongly"), 200);
        assertThat(revoked.get("status").asText()).isEqualTo("REVOKED");
        assertThat(revoked.get("revokeReason").asText()).isEqualTo("Marks were entered wrongly");
        post(admin, revoke, Map.of("reason", "again"), 409);
        assertThat(count("select count(*) from audit_log where action = 'CERTIFICATE_REVOKED' and target_id = ?", id)).isEqualTo(1);
        JsonNode afterRevoke = get(s.s1().token(), "/api/me/certificates", 200).at("/items/0");
        assertThat(afterRevoke.get("status").asText()).isEqualTo("REVOKED");
        assertThat(afterRevoke.has("revokeReason")).isFalse();
        MockHttpServletResponse studentPdf = raw(HttpMethod.GET, s.s1().token(), pdfUrl, null);
        assertThat(studentPdf.getStatus()).isEqualTo(409);
        assertThat(code(json.readTree(studentPdf.getContentAsString(StandardCharsets.UTF_8)))).isEqualTo("CERTIFICATE_REVOKED");
        assertThat(pdfText(pdf(admin, pdfUrl, 200))).contains("REVOKED");
        assertThat(get(null, "/api/public/verify/" + certCode, 200).get("status").asText()).isEqualTo("REVOKED");
        assertThat(count("select count(*) from email_outbox where dedupe_key = ?", "cert:" + id)).as("revoking sends nothing").isEqualTo(1);
    }

    @Test
    void certificatesCanBeIssuedInBulkWithAnAccountOfWhatWasSkipped() throws Exception {
        Setup s = setup();
        String admin = s.admin();
        String bulk = "/api/org/quizzes/" + s.quiz() + "/certificates";

        JsonNode r = post(admin, bulk, Map.of("attemptIds", List.of(s.a1(), s.a2(), 987654321L, s.a1())), 200);
        assertThat(r.get("issued").asInt()).isEqualTo(1);
        assertThat(r.get("skippedCount").asInt()).isEqualTo(2);
        assertThat(r.get("skipped").toString()).contains("NOT_PASSED").contains("NOT_FOUND");
        assertThat(count("select count(*) from certificate where attempt_id = ?", s.a1())).isEqualTo(1);
        JsonNode again = post(admin, bulk, Map.of("attemptIds", List.of(s.a1())), 200);
        assertThat(again.get("issued").asInt()).isZero();
        assertThat(again.get("skipped").toString()).contains("ALREADY_ISSUED");
        assertThat(count("select count(*) from email_outbox where template = 'certificate-issued' and to_address = ?", s.s1().email())).isEqualTo(1);

        // a teacher can only reach their own department's students
        JsonNode t = post(s.t2().token(), bulk, Map.of("attemptIds", List.of(s.a1(), s.a2())), 200);
        assertThat(t.get("issued").asInt()).isZero();
        assertThat(t.get("skipped").toString()).contains("NOT_FOUND").contains("NOT_PASSED");
        // limits and access
        post(admin, bulk, Map.of("attemptIds", List.of()), 400);
        post(admin, bulk, Map.of(), 400);
        List<Long> many = new ArrayList<>();
        for (long i = 1; i <= 501; i++) many.add(i);
        post(admin, bulk, Map.of("attemptIds", many), 400);
        post(s.s1().token(), bulk, Map.of("attemptIds", List.of(s.a1())), 403);
        post(newCollege().admin().token(), bulk, Map.of("attemptIds", List.of(s.a1())), 404);
        post(null, bulk, Map.of("attemptIds", List.of(s.a1())), 401);
    }

    // ------------------------------------------------------------------ 5. public verification

    @Test
    void thePublicCheckShowsOnlyWhatIsPrintedAndEveryMissLooksTheSame() throws Exception {
        Setup s = setup();
        String code = get(s.s1().token(), "/api/attempts/" + s.a1() + "/result-card", 200).get("verificationCode").asText();

        MockHttpServletResponse res = raw(HttpMethod.GET, null, "/api/public/verify/" + code, null);
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getHeader("Cache-Control")).contains("no-store");
        JsonNode v = json.readTree(res.getContentAsString(StandardCharsets.UTF_8));
        Set<String> keys = new HashSet<>();
        v.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder("kind", "status", "studentName", "quizTitle", "ownerName", "result", "grade", "percentage", "date");
        assertThat(v.get("kind").asText()).isEqualTo("RESULT");
        assertThat(v.get("status").asText()).isEqualTo("VALID");
        assertThat(v.get("studentName").asText()).isEqualTo("Mem Ber");
        assertThat(v.get("ownerName").asText()).startsWith("Results College");
        assertThat(v.get("result").asText()).isEqualTo("Pass");
        assertThat(v.get("grade").asText()).isEqualTo("A+");
        assertThat(v.get("percentage").decimalValue()).isEqualByComparingTo("100");
        assertThat(v.get("date").asText()).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(v.toString()).doesNotContain(s.s1().email()).doesNotContain(s.s1().username()).doesNotContain("R" + run);

        // typed by hand: lower case, spaces, no dashes
        get(null, "/api/public/verify/" + code.toLowerCase(), 200);
        get(null, "/api/public/verify/" + code.replace("-", ""), 200);
        // a failed result is still a genuine result
        String failCode = get(s.s2().token(), "/api/attempts/" + s.a2() + "/result-card", 200).get("verificationCode").asText();
        assertThat(get(null, "/api/public/verify/" + failCode, 200).get("result").asText()).isEqualTo("Fail");

        // unknown, malformed, injected: the same answer every time
        JsonNode miss = get(null, "/api/public/verify/QM-AAAA-BBBB", 404);
        for (String bad : new String[]{"QC-AAAA-BBBB", "nonsense", "QM-1111-0000", "x'y--", "QM-AAAA", "x".repeat(300)}) {
            JsonNode other = get(null, "/api/public/verify/" + bad, 404);
            assertThat(other.toString()).as(bad).isEqualTo(miss.toString());
        }
        assertThat(code(miss)).isEqualTo("NOT_FOUND");
        assertThat(miss.toString()).doesNotContain("published").doesNotContain("revoked");
    }

    // ------------------------------------------------------------------ 6. staff summary, CSV, student history

    @Test
    void theSummaryCoversEvaluatedAndPublishedAttemptsInTheCallersScope() throws Exception {
        Setup s = setup();
        String url = "/api/org/quizzes/" + s.quiz() + "/results/summary";
        JsonNode all = get(s.admin(), url, 200);
        assertThat(all.get("count").asLong()).isEqualTo(2);
        assertThat(all.get("published").asLong()).isEqualTo(2);
        assertThat(all.get("held").asLong()).isZero();
        assertThat(all.get("averageScore").decimalValue()).isEqualByComparingTo("7.5");
        assertThat(all.get("averagePercentage").decimalValue()).isEqualByComparingTo("75");
        assertThat(all.get("highestScore").decimalValue()).isEqualByComparingTo("10");
        assertThat(all.get("lowestScore").decimalValue()).isEqualByComparingTo("5");
        assertThat(all.get("passed").asLong()).isEqualTo(1);
        assertThat(all.get("failed").asLong()).isEqualTo(1);
        assertThat(all.get("passRate").decimalValue()).isEqualByComparingTo("50");
        Map<String, Long> dist = new HashMap<>();
        for (JsonNode g : all.get("gradeDistribution")) dist.put(g.get("grade").asText(), g.get("count").asLong());
        assertThat(dist).containsEntry("A+", 1L).containsEntry("D", 1L).containsEntry("F", 0L);

        JsonNode t1 = get(s.t1().token(), url, 200);
        assertThat(t1.get("count").asLong()).isEqualTo(1);
        assertThat(t1.get("averagePercentage").decimalValue()).isEqualByComparingTo("100");
        get(newCollege().admin().token(), url, 404);
        get(s.s1().token(), url, 403);
        get(null, url, 401);
        // a quiz nobody took
        long empty = quiz(s.admin(), List.of(s.d1()), Map.of(), two());
        JsonNode none = get(s.admin(), "/api/org/quizzes/" + empty + "/results/summary", 200);
        assertThat(none.get("count").asLong()).isZero();
        assertThat(none.get("averageScore").isNull()).isTrue();
    }

    @Test
    void theCsvIsStreamedScopedAndSafeInASpreadsheet() throws Exception {
        College a = newCollege();
        long d1 = newDept(a), d2 = newDept(a);
        Member t1 = memberIn(a, "TEACHER", d1);
        Member evil = memberNamed(a, "STUDENT", "=1+1", d1);
        Member plain = memberNamed(a, "STUDENT", "Plain", d2);
        String admin = a.admin().token();
        long quiz = quiz(admin, List.of(d1, d2), Map.of("passMarks", 8), two());
        long e = take(evil, quiz, 2);
        take(plain, quiz, 1);
        post(admin, "/api/org/attempts/" + e + "/certificate", null, 200);

        MockHttpServletResponse res = raw(HttpMethod.GET, admin, "/api/org/quizzes/" + quiz + "/results.csv", null);
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentType()).startsWith("text/csv");
        assertThat(res.getHeader("Content-Disposition")).contains("attachment").contains(".csv");
        byte[] bytes = res.getContentAsByteArray();
        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        String csv = new String(bytes, StandardCharsets.UTF_8).substring(1);
        List<String> lines = csv.lines().toList();
        assertThat(lines).hasSize(3);
        assertThat(lines.get(0)).startsWith("Attempt ID,Student,Username,Registration no,Department");
        assertThat(csv).contains(evil.username()).contains(plain.username());
        assertThat(csv).as("a name that looks like a formula is neutralised").contains("'=1+1 Ber").doesNotContain(",=1+1 Ber");
        String evilRow = lines.stream().filter(l -> l.contains(evil.username())).findFirst().orElseThrow();
        assertThat(evilRow).contains(",A+,").contains(",Pass,").containsPattern(CODE_RESULT).containsPattern(CODE_CERT);
        String plainRow = lines.stream().filter(l -> l.contains(plain.username())).findFirst().orElseThrow();
        assertThat(plainRow).contains(",D,").contains(",Fail,");

        // a teacher gets only the students of their departments
        String teacherCsv = new String(raw(HttpMethod.GET, t1.token(), "/api/org/quizzes/" + quiz + "/results.csv", null).getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(teacherCsv).contains(evil.username()).doesNotContain(plain.username());
        // outside the scope nothing is sent at all
        MockHttpServletResponse other = raw(HttpMethod.GET, newCollege().admin().token(), "/api/org/quizzes/" + quiz + "/results.csv", null);
        assertThat(other.getStatus()).isEqualTo(404);
        assertThat(other.getContentAsString()).doesNotContain("Attempt ID");
        assertThat(raw(HttpMethod.GET, evil.token(), "/api/org/quizzes/" + quiz + "/results.csv", null).getStatus()).isEqualTo(403);
        assertThat(raw(HttpMethod.GET, null, "/api/org/quizzes/" + quiz + "/results.csv", null).getStatus()).isEqualTo(401);
    }

    @Test
    void aStudentsResultHistoryIsPagedAndScopedForStaff() throws Exception {
        Setup s = setup();
        long second = quiz(s.admin(), List.of(s.d1(), s.d2()), Map.of(), two());
        long a3 = take(s.s1(), second, 1);
        String url = "/api/org/students/" + s.s1().userId() + "/results";

        JsonNode all = get(s.admin(), url, 200);
        assertThat(all.get("items")).hasSize(2);
        assertThat(all.at("/items/0/attemptId").asLong()).isEqualTo(a3);      // newest first
        assertThat(all.at("/items/1/attemptId").asLong()).isEqualTo(s.a1());
        assertThat(all.at("/items/1/grade").asText()).isEqualTo("A+");
        assertThat(all.at("/items/1/verificationCode").asText()).matches(CODE_RESULT);
        assertThat(all.at("/items/1/quizTitle").asText()).startsWith("Results ");
        JsonNode first = get(s.admin(), url + "?limit=1", 200);
        assertThat(first.get("items")).hasSize(1);
        JsonNode next = get(s.admin(), url + "?limit=1&cursor=" + first.get("nextCursor").asLong(), 200);
        assertThat(next.at("/items/0/attemptId").asLong()).isEqualTo(s.a1());
        assertThat(next.get("nextCursor").isNull()).isTrue();

        assertThat(get(s.t1().token(), url, 200).get("items")).hasSize(2);
        get(s.t2().token(), url, 404);                                         // not their department's student
        get(newCollege().admin().token(), url, 404);
        get(s.s2().token(), url, 403);
        get(null, url, 401);
        get(s.admin(), "/api/org/students/987654321/results", 404);
        // a staff member is not a student of the college
        get(s.admin(), "/api/org/students/" + s.t1().userId() + "/results", 404);
    }

    // ------------------------------------------------------------------ 7. photo and logo uploads

    @Test
    void profilePhotosAndCollegeLogosAreValidatedReplacedAndIsolated() throws Exception {
        College a = newCollege();
        long d = newDept(a);
        Member s1 = memberIn(a, "STUDENT", d), s2 = memberIn(a, "STUDENT", d);
        Member teacher = memberIn(a, "TEACHER", d);
        String admin = a.admin().token();

        // type is read from the bytes, not the label; size is capped; SVG and text are refused
        byte[] svg = "<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(StandardCharsets.UTF_8);
        assertThat(upload(HttpMethod.PUT, s1.token(), "/api/me/photo", "image/png", svg).getStatus()).isEqualTo(400);
        assertThat(upload(HttpMethod.PUT, s1.token(), "/api/me/photo", "image/svg+xml", svg).getStatus()).isEqualTo(400);
        assertThat(upload(HttpMethod.PUT, s1.token(), "/api/me/photo", "image/png", "just text".getBytes()).getStatus()).isEqualTo(400);
        assertThat(upload(HttpMethod.PUT, s1.token(), "/api/me/photo", "image/png", new byte[0]).getStatus()).isEqualTo(400);
        byte[] big = new byte[2 * 1024 * 1024 + 10];
        byte[] header = png(8, 8);
        System.arraycopy(header, 0, big, 0, header.length);
        assertThat(upload(HttpMethod.PUT, s1.token(), "/api/me/photo", "image/png", big).getStatus()).isEqualTo(400);
        assertThat(upload(HttpMethod.PUT, null, "/api/me/photo", "image/png", png(8, 8)).getStatus()).isEqualTo(401);
        assertThat(count("select count(*) from media_asset where purpose = 'PROFILE_PHOTO' and uploaded_by = ?", s1.userId())).isZero();

        // set, shown on /api/me, replaced (the old file goes), removed
        JsonNode first = uploadOk(HttpMethod.PUT, s1.token(), "/api/me/photo");
        assertThat(first.get("url").asText()).contains("/api/public/media/");
        assertThat(get(s1.token(), "/api/me", 200).at("/user/photoUrl").asText()).isEqualTo(first.get("url").asText());
        assertThat(get(s2.token(), "/api/me", 200).at("/user/photoUrl").isMissingNode() || get(s2.token(), "/api/me", 200).at("/user/photoUrl").isNull()).as("someone else's photo is not mine").isTrue();
        assertThat(raw(HttpMethod.GET, null, first.get("url").asText(), null).getStatus()).isEqualTo(200);
        JsonNode second = uploadOk(HttpMethod.PUT, s1.token(), "/api/me/photo");
        assertThat(second.get("url").asText()).isNotEqualTo(first.get("url").asText());
        assertThat(raw(HttpMethod.GET, null, first.get("url").asText(), null).getStatus()).as("the replaced image is gone").isEqualTo(404);
        assertThat(count("select count(*) from media_asset where purpose = 'PROFILE_PHOTO' and uploaded_by = ?", s1.userId())).isEqualTo(1);
        assertThat(count("select count(*) from audit_log where action = 'PROFILE_PHOTO_CHANGED' and actor_user_id = ?", s1.userId())).isEqualTo(2);
        assertThat(delete(s1.token(), "/api/me/photo", 200).get("url").isNull()).isTrue();
        assertThat(get(s1.token(), "/api/me", 200).at("/user/photoUrl").isNull()).isTrue();
        assertThat(raw(HttpMethod.GET, null, second.get("url").asText(), null).getStatus()).isEqualTo(404);
        delete(s1.token(), "/api/me/photo", 200);   // removing nothing is fine

        // the college logo: the college admin only, shown on the organisation profile, replaced and removed
        assertThat(upload(HttpMethod.PUT, s1.token(), "/api/org/logo", "image/png", png(30, 30)).getStatus()).isEqualTo(403);
        assertThat(upload(HttpMethod.PUT, teacher.token(), "/api/org/logo", "image/png", png(30, 30)).getStatus()).isEqualTo(403);
        assertThat(upload(HttpMethod.PUT, adminToken, "/api/org/logo", "image/png", png(30, 30)).getStatus()).as("the platform admin has no college").isEqualTo(403);
        assertThat(upload(HttpMethod.PUT, admin, "/api/org/logo", "image/png", "no".getBytes()).getStatus()).isEqualTo(400);
        delete(s1.token(), "/api/org/logo", 403);
        assertThat(get(admin, "/api/org/profile", 200).path("logoUrl").asText("").isEmpty()).isTrue();
        JsonNode logo = uploadOk(HttpMethod.PUT, admin, "/api/org/logo");
        assertThat(get(admin, "/api/org/profile", 200).get("logoUrl").asText()).isEqualTo(logo.get("url").asText());
        assertThat(count("select count(*) from media_asset where purpose = 'ORG_LOGO' and organisation_id = ?", a.id())).isEqualTo(1);
        // never listed as a library image
        String logoKey = logo.get("url").asText().substring(logo.get("url").asText().lastIndexOf('/') + 1);
        assertThat(get(adminToken, "/api/admin/media", 200).toString()).doesNotContain(logoKey);
        JsonNode logo2 = uploadOk(HttpMethod.PUT, admin, "/api/org/logo");
        assertThat(raw(HttpMethod.GET, null, logo.get("url").asText(), null).getStatus()).isEqualTo(404);
        assertThat(count("select count(*) from media_asset where purpose = 'ORG_LOGO' and organisation_id = ?", a.id())).isEqualTo(1);
        assertThat(count("select count(*) from audit_log where action = 'ORG_LOGO_CHANGED' and organisation_id = ?", a.id())).isEqualTo(2);
        // another college's logo is its own
        College b = newCollege();
        assertThat(get(b.admin().token(), "/api/org/profile", 200).path("logoUrl").asText("").isEmpty()).isTrue();
        assertThat(delete(admin, "/api/org/logo", 200).get("url").isNull()).isTrue();
        assertThat(raw(HttpMethod.GET, null, logo2.get("url").asText(), null).getStatus()).isEqualTo(404);
    }

    @Test
    void anIndividualCreatorHasAPhotoButNoCollegeLogo() throws Exception {
        String user = uniq("cre");
        post(null, "/api/register", Map.of("firstName", "Cre", "lastName", "Ator", "username", user, "password", PW, "email", user + "@example.test"), 200);
        String t = login(user, PW).get("jwtToken").asText();
        String creator = post(t, "/api/me/creator", Map.of("displayName", "Creator " + user, "slug", "p-" + run + seq.incrementAndGet()), 200).get("jwtToken").asText();
        assertThat(upload(HttpMethod.PUT, creator, "/api/org/logo", "image/png", png(30, 30)).getStatus()).isEqualTo(403);
        JsonNode photo = uploadOk(HttpMethod.PUT, creator, "/api/me/photo");
        assertThat(get(creator, "/api/me", 200).at("/user/photoUrl").asText()).isEqualTo(photo.get("url").asText());
        String key = photo.get("url").asText().substring(photo.get("url").asText().lastIndexOf('/') + 1);
        assertThat(raw(HttpMethod.GET, creator, "/api/creator/media", null).getContentAsString()).doesNotContain(key);
    }
}
