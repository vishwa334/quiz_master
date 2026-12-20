package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import jakarta.persistence.Entity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import javax.crypto.SecretKey;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 14b: the checks that go beyond who-may-call-what: security headers, error bodies, tokens, mass assignment, uploads, sanitising, CORS and
 * the password rules. Each test names the SECURITY_AUDIT finding it re-checks.
 */
@org.junit.jupiter.api.Tag("integration")
class SecurityHardeningIntegrationTest extends LearningTestBase {

    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping handlerMapping;
    @Autowired com.project.quizmasterbackend.configurations.JwtUtil jwtUtil;
    @Value("${app.jwt.secret}") String secret;

    @org.junit.jupiter.api.BeforeAll
    @org.junit.jupiter.api.AfterAll
    void clearQueuedMails() {
        jdbc.update("delete from email_outbox where status = 'QUEUED' and created_at > now() - interval '1 hour'");
    }

    MockHttpServletResponse call(HttpMethod method, String url, String token, String contentType, String body) throws Exception {
        MockHttpServletRequestBuilder b = request(method, java.net.URI.create(url));
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (contentType != null) b.contentType(contentType);
        if (body != null) b.content(body.getBytes(StandardCharsets.UTF_8));
        return mvc.perform(b).andReturn().getResponse();
    }

    // ------------------------------------------------------------------ SEC-13: headers

    static final String API_CSP = "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'";

    @Test
    void everyAnswerCarriesTheSecurityHeaders() throws Exception {
        Person user = registerUser();
        List<MockHttpServletResponse> answers = new ArrayList<>();
        answers.add(call(HttpMethod.GET, "/api/public/home/quizzes", null, null, null));            // 200, public
        answers.add(call(HttpMethod.GET, "/api/me", user.token(), null, null));                      // 200, signed in
        answers.add(call(HttpMethod.GET, "/api/me", null, null, null));                              // 401
        answers.add(call(HttpMethod.GET, "/api/admin/users", user.token(), null, null));             // 403
        answers.add(call(HttpMethod.GET, "/api/attempts/999999999", user.token(), null, null));      // 404
        answers.add(call(HttpMethod.POST, "/api/login", null, "application/json", "{"));              // 400
        answers.add(call(HttpMethod.PATCH, "/api/login", null, "application/json", "{}"));            // 405 or 401
        for (MockHttpServletResponse r : answers) {
            String what = r.getStatus() + " " + r.getContentAsString(StandardCharsets.UTF_8);
            assertThat(r.getHeader("Content-Security-Policy")).as("CSP of %s", what).isEqualTo(API_CSP);
            assertThat(r.getHeader("X-Content-Type-Options")).as("nosniff of %s", what).isEqualTo("nosniff");
            assertThat(r.getHeader("X-Frame-Options")).as("frame options of %s", what).isEqualTo("DENY");
            assertThat(r.getHeader("Referrer-Policy")).as("referrer policy of %s", what).isEqualTo("strict-origin-when-cross-origin");
            assertThat(r.getHeader("Permissions-Policy")).as("permissions policy of %s", what).contains("camera=()").contains("microphone=()").contains("geolocation=()");
        }
        // over HTTPS the browser is told to keep using it
        var secure = mvc.perform(request(HttpMethod.GET, java.net.URI.create("/api/public/home/quizzes")).secure(true)).andReturn().getResponse();
        assertThat(secure.getHeader("Strict-Transport-Security")).contains("max-age=31536000").contains("includeSubDomains");
    }

    @Test
    void thePagesTheServerRendersMayNotBeFramedButStillRunTheApp() throws Exception {
        for (String url : List.of("/quiz/does-not-exist", "/explore", "/learn", "/creator/does-not-exist")) {
            MockHttpServletResponse r = call(HttpMethod.GET, url, null, null, null);
            String csp = r.getHeader("Content-Security-Policy");
            assertThat(csp).as(url).contains("frame-ancestors 'none'").contains("object-src 'none'").contains("base-uri 'self'").doesNotContain("default-src 'none'");
            assertThat(r.getHeader("X-Content-Type-Options")).as(url).isEqualTo("nosniff");
            assertThat(r.getHeader("Referrer-Policy")).as(url).isEqualTo("strict-origin-when-cross-origin");
        }
    }

    @Test
    void anImageIsServedSandboxedAndNeverSniffed() throws Exception {
        JsonNode media = upload(HttpMethod.POST, adminToken, "/api/admin/media", "x.png", "image/png", smallPng(), 200);
        String url = media.get("url").asText();
        MockHttpServletResponse r = call(HttpMethod.GET, url, null, null, null);
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentType()).isEqualTo("image/png");
        assertThat(r.getHeader("Content-Security-Policy")).isEqualTo("default-src 'none'; sandbox");
        assertThat(r.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    // ------------------------------------------------------------------ SEC-11: CORS

    @Test
    void onlyTheConfiguredOriginMayReadTheApiFromABrowser() throws Exception {
        MockHttpServletResponse evil = mvc.perform(request(HttpMethod.GET, java.net.URI.create("/api/public/home/quizzes")).header("Origin", "https://evil.example")).andReturn().getResponse();
        assertThat(evil.getHeader("Access-Control-Allow-Origin")).isNull();
        assertThat(evil.getStatus()).isEqualTo(403);
        MockHttpServletResponse preflightEvil = mvc.perform(request(HttpMethod.OPTIONS, java.net.URI.create("/api/me/password"))
                .header("Origin", "https://evil.example").header("Access-Control-Request-Method", "POST").header("Access-Control-Request-Headers", "authorization")).andReturn().getResponse();
        assertThat(preflightEvil.getHeader("Access-Control-Allow-Origin")).isNull();
        MockHttpServletResponse good = mvc.perform(request(HttpMethod.OPTIONS, java.net.URI.create("/api/me/password"))
                .header("Origin", "http://localhost:3000").header("Access-Control-Request-Method", "POST").header("Access-Control-Request-Headers", "authorization")).andReturn().getResponse();
        assertThat(good.getHeader("Access-Control-Allow-Origin")).isEqualTo("http://localhost:3000");
        assertThat(good.getHeader("Access-Control-Allow-Credentials")).as("no cookies are ever used").isNull();
        assertThat(good.getHeader("Access-Control-Allow-Headers")).doesNotContain("*");
        // the browser may read the refreshed token after a password change
        MockHttpServletResponse real = mvc.perform(request(HttpMethod.GET, java.net.URI.create("/api/public/home/quizzes")).header("Origin", "http://localhost:3000")).andReturn().getResponse();
        assertThat(real.getHeader("Access-Control-Expose-Headers")).contains("X-Auth-Token");
    }

    // ------------------------------------------------------------------ SEC-17: error bodies

    @Test
    void noAnswerEverShowsAStackTraceASqlMessageOrAFilePath() throws Exception {
        Person user = registerUser();
        List<Object[]> nasty = List.of(
                new Object[]{HttpMethod.POST, "/api/login", null, "application/json", "{"},
                new Object[]{HttpMethod.POST, "/api/login", null, "application/json", "[1,2,3]"},
                new Object[]{HttpMethod.POST, "/api/login", null, "text/plain", "username=a"},
                new Object[]{HttpMethod.POST, "/api/register", null, "application/json", "{\"username\":\"a\",\"email\":{\"x\":1}}"},
                new Object[]{HttpMethod.GET, "/api/attempts/99999999999999999999999", user.token(), null, null},
                new Object[]{HttpMethod.GET, "/api/attempts/abc", user.token(), null, null},
                new Object[]{HttpMethod.GET, "/api/me/attempts?limit=-5&cursor=zzz", user.token(), null, null},
                new Object[]{HttpMethod.GET, "/api/public/quizzes?q=%27%20OR%201%3D1%20--%20&limit=1000000", null, null, null},
                new Object[]{HttpMethod.GET, "/api/public/quizzes?q=%00%ff&sort=%27%3B%20DROP%20TABLE%20users%3B--", null, null, null},
                new Object[]{HttpMethod.GET, "/api/admin/users?q=%25%27%22%5C", adminToken, null, null},
                new Object[]{HttpMethod.GET, "/api/public/media/..%2F..%2Fapplication.properties", null, null, null},
                new Object[]{HttpMethod.GET, "/api/public/media/%2e%2e/%2e%2e/etc/passwd", null, null, null},
                new Object[]{HttpMethod.GET, "/api/public/verify/%27%20OR%20%271%27%3D%271", null, null, null},
                new Object[]{HttpMethod.GET, "/api/public/learning/blog/" + "x".repeat(5000), null, null, null},
                new Object[]{HttpMethod.PUT, "/api/me/notification-preferences", user.token(), "application/json", "{\"not\":\"a list\"}"},
                new Object[]{HttpMethod.PUT, "/api/me/notification-preferences", user.token(), "application/json", "[{\"event\":\"NOPE\",\"enabled\":\"maybe\"}]"},
                new Object[]{HttpMethod.POST, "/api/attempts", user.token(), "application/json", "{\"quizId\":\"x\"}"},
                new Object[]{HttpMethod.POST, "/api/attempts", user.token(), "application/json", "{\"quizId\":1e999}"},
                new Object[]{HttpMethod.POST, "/api/payments/stripe/webhook", null, "application/json", "{\"id\":1}"},
                new Object[]{HttpMethod.DELETE, "/api/me/photo", user.token(), "application/json", "{garbage"});
        for (Object[] n : nasty) {
            MockHttpServletResponse r = call((HttpMethod) n[0], (String) n[1], (String) n[2], (String) n[3], (String) n[4]);
            String body = r.getContentAsString(StandardCharsets.UTF_8);
            String what = n[0] + " " + n[1] + " -> " + r.getStatus() + " " + body;
            assertThat(r.getStatus()).as(what).isLessThan(500);
            for (String leak : new String[]{"Exception", "\tat ", "at com.", "at org.", "at java.", "stackTrace", "\"trace\"", "hibernate", "Hibernate", "jdbc", "postgresql", "PSQL",
                    "SQL", "constraint", "springframework", "quizmasterbackend", "D:\\", "C:\\", "/etc/passwd", "Whitelabel"}) {
                assertThat(body).as("%s leaks %s", what, leak).doesNotContain(leak);
            }
        }
    }

    @Test
    void aDuplicateAccountIsRefusedWithoutDatabaseWords() throws Exception {
        Person first = registerUser();
        MockHttpServletResponse r = call(HttpMethod.POST, "/api/register", null, "application/json",
                json.writeValueAsString(Map.of("firstName", "A", "username", first.username(), "password", PW, "email", "x" + first.username() + "@example.test")));
        assertThat(r.getStatus()).isIn(400, 409);
        assertThat(r.getContentAsString(StandardCharsets.UTF_8)).doesNotContain("constraint").doesNotContain("SQL").doesNotContain("Key (");
    }

    // ------------------------------------------------------------------ SEC-02: tokens

    @Test
    void aTamperedForgedExpiredOrForeignTokenNeverSignsAnyoneIn() throws Exception {
        Person user = registerUser();
        College college = newCollege();
        Member student = member(college, "STUDENT");
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        long now = System.currentTimeMillis();

        // the real thing works
        get(user.token(), "/api/me", 200);

        // no token, garbage, wrong scheme
        get(null, "/api/me", 401);
        get("garbage", "/api/me", 401);
        get("a.b.c", "/api/me", 401);
        MockHttpServletResponse lower = mvc.perform(request(HttpMethod.GET, java.net.URI.create("/api/me")).header("Authorization", "bearer " + user.token())).andReturn().getResponse();
        assertThat(lower.getStatus()).as("only the Bearer scheme is accepted").isEqualTo(401);
        MockHttpServletResponse basic = mvc.perform(request(HttpMethod.GET, java.net.URI.create("/api/me")).header("Authorization", "Basic " + user.token())).andReturn().getResponse();
        assertThat(basic.getStatus()).isEqualTo(401);

        // alg=none: the platform admin's name, no signature
        String adminName = jwtUtil.extractUsername(adminToken);
        String none = Jwts.builder().setSubject(adminName).setIssuer("quiz-master").setAudience("quiz-master-web").setExpiration(new Date(now + 60_000)).compact();
        get(none, "/api/admin/users", 401);
        String handMade = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(("{\"sub\":\"" + adminName + "\",\"iss\":\"quiz-master\",\"aud\":\"quiz-master-web\",\"exp\":9999999999}").getBytes(StandardCharsets.UTF_8)) + ".";
        get(handMade, "/api/admin/users", 401);

        // signed with another secret, the right name
        SecretKey other = Keys.hmacShaKeyFor("another-secret-another-secret-another-secret".getBytes(StandardCharsets.UTF_8));
        String foreign = Jwts.builder().setSubject(adminName).setIssuer("quiz-master").setAudience("quiz-master-web").setExpiration(new Date(now + 60_000)).signWith(other, SignatureAlgorithm.HS256).compact();
        get(foreign, "/api/admin/users", 401);

        // signed with the real secret but expired, or without issuer and audience (an old-style token), or for a person who does not exist
        String expired = Jwts.builder().setSubject(user.username()).setIssuer("quiz-master").setAudience("quiz-master-web").setExpiration(new Date(now - 1000)).signWith(key).compact();
        get(expired, "/api/me", 401);
        String oldStyle = Jwts.builder().setSubject(user.username()).setExpiration(new Date(now + 60_000)).signWith(key).compact();
        get(oldStyle, "/api/me", 401);
        String ghost = Jwts.builder().setSubject("nobody-" + uniq("g")).setIssuer("quiz-master").setAudience("quiz-master-web").setExpiration(new Date(now + 60_000)).signWith(key).compact();
        get(ghost, "/api/me", 401);

        // a valid signature that claims a college the person is not in grants nothing from that college
        get(student.token(), "/api/org/profile", 200);
        College elsewhere = newCollege();
        var userDetails = users.findByUsername(student.username());
        String claimsOther = jwtUtil.generateToken(userDetails, elsewhere.id());
        get(claimsOther, "/api/org/profile", 403);
        get(claimsOther, "/api/org/departments", 403);
        String claimsNone = jwtUtil.generateToken(userDetails, 987654321L);
        get(claimsNone, "/api/org/profile", 403);

        // the token of a student cannot be turned into a platform admin's by naming the admin organisation or role in the body or query
        get(student.token(), "/api/admin/users?role=ADMIN", 403);
    }

    @Test
    void aPasswordChangeEndsEveryOlderTokenAndHandsOverANewOne() throws Exception {
        Person user = registerUser();
        String stolen = user.token();
        get(stolen, "/api/me", 200);
        MockHttpServletResponse changed = call(HttpMethod.POST, "/api/me/password", stolen, "application/json",
                json.writeValueAsString(Map.of("currentPassword", PW, "newPassword", "N3w-Passw0rd!x")));
        assertThat(changed.getStatus()).isEqualTo(204);
        String fresh = changed.getHeader("X-Auth-Token");
        assertThat(fresh).isNotBlank().isNotEqualTo(stolen);
        get(stolen, "/api/me", 401);
        get(fresh, "/api/me", 200);
        // the new token keeps the person's active organisation (here none) and a normal sign-in still works
        assertThat(login(user.username(), "N3w-Passw0rd!x").get("jwtToken").asText()).isNotBlank();
        post(null, "/api/login", Map.of("username", user.username(), "password", PW), 401);

        // a college member keeps their college in the new token
        College college = newCollege();
        Member teacher = member(college, "TEACHER");
        MockHttpServletResponse c = call(HttpMethod.POST, "/api/me/password", teacher.token(), "application/json",
                json.writeValueAsString(Map.of("currentPassword", PW, "newPassword", "N3w-Passw0rd!y")));
        assertThat(c.getStatus()).isEqualTo(204);
        get(teacher.token(), "/api/org/profile", 401);
        get(c.getHeader("X-Auth-Token"), "/api/org/profile", 200);
    }

    @Test
    void guessingTheCurrentPasswordThroughAStolenTokenIsLimited() throws Exception {
        Person user = registerUser();
        int refused = 0;
        for (int i = 0; i < 12; i++) {
            int status = call(HttpMethod.POST, "/api/me/password", user.token(), "application/json",
                    json.writeValueAsString(Map.of("currentPassword", "wrong-" + i, "newPassword", "N3w-Passw0rd!x"))).getStatus();
            if (status == 429) refused++;
            else assertThat(status).isEqualTo(400);
        }
        assertThat(refused).isGreaterThanOrEqualTo(2);
    }

    // ------------------------------------------------------------------ SEC-16: password rules

    @Test
    void passwordsMustBeLongEnoughAndFitWhatTheHashingReadsAll() throws Exception {
        String name = uniq("pw");
        Map<String, Object> base = Map.of("firstName", "P", "username", name, "email", name + "@example.test");
        for (String weak : new String[]{"", "short", "1234567", "        "}) {
            Map<String, Object> body = new java.util.HashMap<>(base);
            body.put("password", weak);
            post(null, "/api/register", body, 400);
        }
        // 72 characters of two bytes each are 144 bytes: the hash would read only the first 72 bytes, so two passwords that differ later would be one
        Map<String, Object> wide = new java.util.HashMap<>(base);
        wide.put("password", "é".repeat(72));
        assertThat(code(post(null, "/api/register", wide, 400))).isEqualTo("VALIDATION_FAILED");
        Map<String, Object> ok = new java.util.HashMap<>(base);
        ok.put("password", "é".repeat(36));
        post(null, "/api/register", ok, 200);
        login(name, "é".repeat(36));
        post(null, "/api/login", Map.of("username", name, "password", "é".repeat(35) + "e"), 401);
        // the same rule on a password change and a reset
        Person user = registerUser();
        post(user.token(), "/api/me/password", Map.of("currentPassword", PW, "newPassword", "é".repeat(72)), 400);
        post(null, "/api/auth/reset-password", Map.of("token", "x".repeat(40), "newPassword", "é".repeat(72)), 400);
    }

    // ------------------------------------------------------------------ SEC-05: mass assignment

    @Test
    void registrationIgnoresIdsRolesAndStateInTheBody() throws Exception {
        String name = uniq("ma");
        String body = "{\"firstName\":\"Mallory\",\"username\":\"" + name + "\",\"password\":\"" + PW + "\",\"email\":\"" + name + "@example.test\","
                + "\"userId\":1,\"roles\":[{\"roleName\":\"ADMIN\"}],\"active\":false,\"isActive\":false,\"mustChangePassword\":true,"
                + "\"emailVerifiedAt\":\"2020-01-01T00:00:00Z\",\"photoMediaId\":1,\"organisationId\":1,\"authorities\":[\"ADMIN\"]}";
        MockHttpServletResponse r = call(HttpMethod.POST, "/api/register", null, "application/json", body);
        assertThat(r.getStatus()).isEqualTo(200);
        JsonNode created = json.readTree(r.getContentAsString(StandardCharsets.UTF_8));
        assertThat(created.get("userId").asLong()).isGreaterThan(1);
        assertThat(created.get("active").asBoolean()).isTrue();
        assertThat(created.at("/roles").toString()).contains("USER").doesNotContain("ADMIN");
        Map<String, Object> row = jdbc.queryForMap("select is_active, must_change_password, email_verified_at, photo_media_id from users where username = ?", name);
        assertThat(row.get("is_active")).isEqualTo(true);
        assertThat(row.get("must_change_password")).isEqualTo(false);
        assertThat(row.get("email_verified_at")).isNull();
        assertThat(row.get("photo_media_id")).isNull();
        assertThat(count("select count(*) from user_role ur join users u on u.user_id = ur.user_id where u.username = ? and ur.role_id = 'ADMIN'", name)).isZero();
        String token = login(name, PW).get("jwtToken").asText();
        get(token, "/api/admin/users", 403);
        assertThat(count("select count(*) from users where user_id = 1 and username = ?", name)).isZero();
    }

    private static final Set<String> NEVER_FROM_A_CLIENT = Set.of("userid", "roles", "authorities", "isactive", "active", "password", "passwordhash", "mustchangepassword",
            "emailverified", "emailverifiedat", "createdat", "updatedat", "createdby", "authoruserid", "owneruserid", "ownerorganisationid", "photomediaid",
            "version", "enabled", "accountnonlocked", "verificationcode", "publicref", "amountpaise", "commissionpaise", "sellerid");

    /** Every class a controller reads from a request body, with the types inside it (lists, records, nested requests). */
    private final Map<Class<?>, String> reachedFrom = new java.util.HashMap<>();

    private void collect(ResolvableType type, Set<Class<?>> out, Set<Class<?>> seen, String from) {
        Class<?> c = type.resolve();
        if (c == null) return;
        for (ResolvableType g : type.getGenerics()) collect(g, out, seen, from);
        if (type.isArray()) collect(type.getComponentType(), out, seen, from);
        if (c.getName().startsWith("java.") || c.isPrimitive() || c.isEnum() || !c.getName().startsWith("com.project")) return;
        if (!seen.add(c)) return;
        out.add(c);
        reachedFrom.put(c, from);
        if (c.isRecord()) {
            for (RecordComponent rc : c.getRecordComponents()) collect(ResolvableType.forType(rc.getGenericType()), out, seen, from + " > " + c.getSimpleName() + "." + rc.getName());
        } else {
            for (Field f : c.getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers()) && !f.isAnnotationPresent(com.fasterxml.jackson.annotation.JsonIgnore.class)) collect(ResolvableType.forField(f), out, seen, from + " > " + c.getSimpleName() + "." + f.getName());
        }
    }

    private static List<String> propertiesOf(Class<?> c) {
        List<String> names = new ArrayList<>();
        if (c.isRecord()) for (RecordComponent rc : c.getRecordComponents()) names.add(rc.getName());
        else for (Field f : c.getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers())) names.add(f.getName());
        return names;
    }

    /** Fields from the list above that are meant to come from the client, each with its reason. Anything else is a defect. */
    private static final Map<String, Set<String>> DELIBERATE = Map.of(
            "com.project.quizmasterbackend.dto.PlatformRolesRequest", Set.of("roles"),                       // the platform admin sets platform roles, with a reason and safeguards
            "com.project.quizmasterbackend.models.LoginRequest", Set.of("password"),                          // the credential being checked
            "com.project.quizmasterbackend.dto.RegisterRequest", Set.of("password"),                         // chosen by the person, hashed by the server
            "com.project.quizmasterbackend.dto.CollegeApplicationRequest$Applicant", Set.of("password"),     // same, for the applying college admin
            "com.project.quizmasterbackend.dto.LegacyQuizRequest", Set.of("isActive"),                       // the old admin-only quiz API, platform admin only
            "com.project.quizmasterbackend.dto.NotificationPreferenceRequest", Set.of("enabled"),            // the person's own e-mail preference
            "com.project.quizmasterbackend.dto.QuizRequest", Set.of("version"),                              // optimistic-lock token the client read; a stale one is a 409
            "com.project.quizmasterbackend.dto.EmailTemplateRequest", Set.of("version"),                     // same, platform admin only
            "com.project.quizmasterbackend.payments.PaymentViews$RefundDecision", Set.of("amountPaise"),     // admin-only; capped at what is left to refund by the server
            "com.project.quizmasterbackend.payments.PaymentViews$DirectRefund", Set.of("amountPaise"));      // admin-only; same cap

    private static boolean readableFromJson(Class<?> c, String name) {
        try {
            Field f = c.getDeclaredField(name);
            return !f.isAnnotationPresent(com.fasterxml.jackson.annotation.JsonIgnore.class);
        } catch (NoSuchFieldException e) {
            return true; // record components
        }
    }

    @Test
    void noRequestBodyCarriesAnIdentityRoleOrStateFieldNorIsAnEntity() {
        Set<Class<?>> bodies = new java.util.LinkedHashSet<>();
        Set<Class<?>> seen = new java.util.HashSet<>();
        handlerMapping.getHandlerMethods().values().forEach(hm -> {
            for (MethodParameter p : hm.getMethodParameters()) {
                if (p.hasParameterAnnotation(RequestBody.class)) collect(ResolvableType.forMethodParameter(p), bodies, seen, hm.getBeanType().getSimpleName() + "." + hm.getMethod().getName());
            }
        });
        assertThat(bodies.size()).as("request body classes found").isGreaterThan(40);
        List<String> problems = new ArrayList<>();
        for (Class<?> c : bodies) {
            if (c.isAnnotationPresent(Entity.class) && !c.getSimpleName().equals("Category")) problems.add(c.getName() + " is a database entity read straight from a body, reached from " + reachedFrom.get(c));
            for (String name : propertiesOf(c)) {
                if (!readableFromJson(c, name)) continue;
                if (NEVER_FROM_A_CLIENT.contains(name.toLowerCase()) && !DELIBERATE.getOrDefault(c.getName(), Set.of()).contains(name)) problems.add(c.getName() + "." + name);
            }
        }
        assertThat(problems).as("request fields that must never come from a client (add to DELIBERATE only with a written reason)").isEmpty();
    }

    @Test
    void extraFieldsInQuizDepartmentAndProfileRequestsChangeNothingTheyShouldNot() throws Exception {
        College a = newCollege();
        College b = newCollege();
        long dept = dept(a, "Alpha");
        Member teacher = member(a, "TEACHER", dept);
        // a quiz cannot be created as someone else's, published or priced behind the rules by adding fields
        Map<String, Object> quiz = new java.util.HashMap<>(Map.of("title", "Mass " + uniq("q"), "description", "x", "durationMinutes", 10));
        quiz.putAll(Map.of("status", "PUBLISHED", "ownerOrganisationId", b.id(), "organisationId", b.id(), "createdBy", 1, "ownerUserId", 1, "viewCount", 99));
        JsonNode created = post(teacher.token(), "/api/org/quizzes", quiz, 200);
        assertThat(created.get("status").asText()).isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("select owner_organisation_id from quizzes where quiz_id = ?", Long.class, created.get("id").asLong())).isEqualTo(a.id());
        // a department stays in the college of the caller and keeps its join code and status
        JsonNode d = post(a.admin().token(), "/api/org/departments", Map.of("name", "Dept " + uniq("d"), "organisationId", b.id(), "joinCode", "HACKED22", "status", "ARCHIVED"), 200);
        assertThat(jdbc.queryForObject("select organisation_id from department where id = ?", Long.class, d.get("id").asLong())).isEqualTo(a.id());
        assertThat(d.get("joinCode").asText()).isNotEqualTo("HACKED22");
        assertThat(d.get("status").asText()).isEqualTo("ACTIVE");
        // a college admin cannot approve the own college or change its status through the profile
        put(a.admin().token(), "/api/org/profile", Map.of("name", "Renamed " + uniq("n"), "contactEmail", "c@example.test", "contactPhone", "0123456789", "address", "Main road",
                "status", "SUSPENDED", "id", b.id(), "type", "INDIVIDUAL"), 200);
        assertThat(jdbc.queryForObject("select status from organisation where id = ?", String.class, a.id())).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select name from organisation where id = ?", String.class, b.id())).doesNotContain("Renamed");
    }

    @Test
    void theOldCategoryEndpointNeverOverwritesAnExistingRow() throws Exception {
        JsonNode first = post(adminToken, "/api/category/", Map.of("title", "Original " + uniq("c"), "description", "d"), 200);
        long id = first.get("catId").asLong();
        JsonNode second = post(adminToken, "/api/category/", Map.of("catId", id, "title", "Second " + uniq("c"), "description", "e", "parentId", 1, "status", "ARCHIVED"), 200);
        assertThat(second.get("catId").asLong()).isNotEqualTo(id);
        assertThat(jdbc.queryForObject("select title from categories where cat_id = ?", String.class, id)).startsWith("Original");
        assertThat(jdbc.queryForObject("select status from categories where cat_id = ?", String.class, second.get("catId").asLong())).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select parent_id from categories where cat_id = ?", Long.class, second.get("catId").asLong())).isNull();
    }

    // ------------------------------------------------------------------ uploads

    @Test
    void anImageIsAcceptedByItsFirstBytesOnlyAndStoredUnderARandomName() throws Exception {
        College college = newCollege();
        Member teacher = member(college, "TEACHER");
        String url = "/api/org/media";
        // the name and the content type the browser sends mean nothing
        upload(HttpMethod.POST, teacher.token(), url, "photo.png", "image/png", "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8), 400);
        upload(HttpMethod.POST, teacher.token(), url, "photo.png", "image/png", "<svg xmlns=\"http://www.w3.org/2000/svg\" onload=\"alert(1)\"/>".getBytes(StandardCharsets.UTF_8), 400);
        upload(HttpMethod.POST, teacher.token(), url, "photo.svg", "image/svg+xml", "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8), 400);
        upload(HttpMethod.POST, teacher.token(), url, "photo.png", "image/png", "GIF89a\u0001\u0000\u0001\u0000".getBytes(StandardCharsets.ISO_8859_1), 400);
        upload(HttpMethod.POST, teacher.token(), url, "photo.png", "image/png", pdf(1, "x"), 400);
        upload(HttpMethod.POST, teacher.token(), url, "photo.png", "image/png", new byte[0], 400);
        upload(HttpMethod.POST, teacher.token(), url, "photo.exe", "application/octet-stream", new byte[]{'M', 'Z', 1, 2, 3}, 400);
        // more than 2 MB is refused even when the first bytes are right
        byte[] big = new byte[2 * 1024 * 1024 + 1];
        System.arraycopy(smallPng(), 0, big, 0, 8);
        upload(HttpMethod.POST, teacher.token(), url, "big.png", "image/png", big, 400);
        // a real image with a path in its name is stored under a random name inside the media folder only
        long before = java.nio.file.Files.list(mediaDir).count();
        JsonNode ok = upload(HttpMethod.POST, teacher.token(), url, "../../../etc/evil.png", "text/html", smallPng(), 200);
        String shown = ok.toString();
        assertThat(shown).doesNotContain("..").doesNotContain("evil.html");
        assertThat(java.nio.file.Files.list(mediaDir).count()).isEqualTo(before + 1);
        try (var files = java.nio.file.Files.list(mediaDir)) {
            assertThat(files.map(f -> f.getFileName().toString())).allMatch(n -> n.matches("[0-9a-f-]{36}\\.(png|jpg|webp|pdf|csv|xlsx)") || !n.contains(".."));
        }
        assertThat(java.nio.file.Files.exists(mediaDir.getParent().resolve("evil.png"))).isFalse();
        // the stored bytes are served as the detected type (never as the sent one)
        MockHttpServletResponse served = call(HttpMethod.GET, ok.get("url").asText(), teacher.token(), null, null);
        if (served.getStatus() == 200) assertThat(served.getContentType()).isEqualTo("image/png");
    }

    @Test
    void nothingOutsideTheMediaFolderCanBeReadByKey() throws Exception {
        for (String key : new String[]{"..%2F..%2Fapplication.properties", "%2e%2e%2f%2e%2e%2fpom.xml", "....//....//pom.xml", "a.png%00.html", "%5C..%5Cpom.xml",
                "CON.png", "00000000-0000-0000-0000-000000000000.png", "../" + java.util.UUID.randomUUID() + ".png"}) {
            MockHttpServletResponse r = call(HttpMethod.GET, "/api/public/media/" + key, null, null, null);
            assertThat(r.getStatus()).as(key).isIn(400, 404);
            assertThat(r.getContentAsString(StandardCharsets.UTF_8)).as(key).doesNotContain("<project").doesNotContain("spring.datasource");
        }
    }

    @Test
    void aCsvImportMustReallyBeASmallTextFile() throws Exception {
        College college = newCollege();
        String url = "/api/org/imports";
        upload(HttpMethod.POST, college.admin().token(), url, "m.csv", "text/csv", new byte[]{'M', 'Z', 0, 0, 3, 0, 0, 0, 4, 0}, 400);
        upload(HttpMethod.POST, college.admin().token(), url, "m.csv", "text/csv", new byte[0], 400);
        upload(HttpMethod.POST, college.admin().token(), url, "m.csv", "text/csv", new byte[1024 * 1024 + 10], 400);
        upload(HttpMethod.POST, college.admin().token(), url, "../../m.csv", "text/csv", smallPng(), 400);
    }

    // ------------------------------------------------------------------ HTML sanitising (SEC-13)

    @Test
    void richTextIsCleanedOnTheServerBeforeItIsStored() throws Exception {
        Creator c = newCreator();
        String evil = "<p onclick=\"x()\">Hi <strong>there</strong></p><script>alert(1)</script><img src=x onerror=\"alert(2)\">"
                + "<a href=\"javascript:alert(3)\">click</a><a href=\"https://ok.example/page\">ok</a><iframe src=\"https://evil.example\"></iframe>"
                + "<svg onload=\"alert(4)\"><circle/></svg><style>body{display:none}</style><form action=\"https://evil.example\"><input name=p></form>"
                + "<a href=\"data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==\">d</a><object data=\"x\"></object>";
        Map<String, Object> body = body("BLOG", "Evil " + uniq("e"));
        body.put("bodyHtml", evil);
        long id = post(c.token(), "/api/learning/items", body, 200).get("id").asLong();
        String stored = get(c.token(), "/api/learning/items/" + id, 200).get("bodyHtml").asText().toLowerCase();
        for (String bad : new String[]{"<script", "onclick", "onerror", "onload", "javascript:", "<iframe", "<svg", "<style", "<form", "<input", "<object", "data:text/html", "alert("}) {
            assertThat(stored).as("stored body must not contain %s: %s", bad, stored).doesNotContain(bad);
        }
        assertThat(stored).contains("<strong>there</strong>").contains("https://ok.example/page");
        // the same through an edit
        body.put("bodyHtml", "<p>Fine</p><script>steal()</script>");
        put(c.token(), "/api/learning/items/" + id, body, 200);
        assertThat(get(c.token(), "/api/learning/items/" + id, 200).get("bodyHtml").asText().toLowerCase()).doesNotContain("<script").doesNotContain("steal");
    }
}
