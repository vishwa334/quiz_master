package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Phase 14b: the access matrix. Every endpoint the server maps (read from {@code RequestMappingHandlerMapping}, so a new one cannot be forgotten)
 * must have an entry below that says who may call it. Seven kinds of caller are tried on every endpoint:
 * <pre>
 *   A anonymous   U signed-in person with no college (USER)   S college student   T college teacher
 *   C college admin   R individual creator   P platform admin
 * </pre>
 * A caller who is not allowed must get 401 (anonymous) or 403 FORBIDDEN (everybody else) and nothing must happen. A caller who is allowed must get
 * past the access layer (any other answer: 200, 400 for the empty test body, 404 for the made-up id, ...). An endpoint without an entry, and an entry
 * without an endpoint, both fail this test: the table is the written-down access policy.
 */
@org.junit.jupiter.api.Tag("integration")
class AccessMatrixIntegrationTest extends LearningTestBase {

    static final String ALL = "AUSTCRP";
    static final String AUTH = "USTCRP";
    static final String PADM = "P";
    static final String STAFF = "PCTR";        // platform admin, college admin, teacher, creator
    static final String ORGANY = "STC";        // members of a college
    static final String CADM = "C";
    static final String CT = "CT";
    static final String CREATOR = "R";
    static final String USERAUTH = "USTCR";    // has the USER role (everybody but the platform admin)
    static final String NONE = "";

    /** "METHOD pattern [required query parameters]" to the callers who may use it. */
    static final Map<String, String> POLICY = new LinkedHashMap<>();

    static void p(String endpoint, String allowed) {
        assertThat(POLICY.put(endpoint, allowed)).as("duplicate entry %s", endpoint).isNull();
    }

    static {
        // ---- identity, account
        p("POST /api/register", ALL);
        p("POST /api/login", ALL);
        p("POST /api/auth/forgot-password", ALL);
        p("POST /api/auth/reset-password", ALL);
        p("POST /api/auth/verify-email", ALL);
        p("POST /api/me/email/verify-request", AUTH);
        p("GET /api/me", AUTH);
        p("POST /api/me/password", AUTH);
        p("POST /api/me/email", AUTH);
        p("POST /api/me/memberships", USERAUTH);
        p("POST /api/auth/switch-organisation", AUTH);
        p("POST /api/public/college-applications", ALL);
        p("PUT /api/me/photo", AUTH);
        p("DELETE /api/me/photo", AUTH);
        p("GET /api/me/notification-preferences", AUTH);
        p("PUT /api/me/notification-preferences", AUTH);
        p("GET /api/me/exams", AUTH);
        p("GET /api/me/quizzes/{slug}/status", AUTH);
        p("GET /api/me/attempts", AUTH);
        p("GET /api/me/payments", AUTH);
        p("GET /api/me/certificates", AUTH);
        p("GET /api/creators/slug-suggestion", AUTH);
        p("GET /api/creators/slug-available", AUTH);
        p("POST /api/me/creator", AUTH);

        // ---- public site, public quizzes, creators, verification, SEO pages, learning (reading)
        p("GET /api/public/contact/status", ALL);
        p("POST /api/public/contact", ALL);
        // Phase 16.2: key discovery of the API security layer, public by design (public keys and the time only)
        p("GET /api/security/keys", ALL);
        p("GET /api/security/time", ALL);
        // Phase 16.4: device keys. Own devices need a sign-in (any role); the per-person view and the revoke of anybody's device are for the platform admin.
        p("POST /api/security/devices/challenges", AUTH);
        p("POST /api/security/devices", AUTH);
        p("POST /api/security/devices/{deviceId}/activate", AUTH);
        p("POST /api/security/devices/{deviceId}/rotate", AUTH);
        p("GET /api/security/devices", AUTH);
        p("DELETE /api/security/devices/{deviceId}", AUTH);
        p("GET /api/admin/security/devices", PADM);
        p("DELETE /api/admin/security/devices/{deviceId}", PADM);
        p("GET /api/public/site-content/{page}", ALL);
        p("GET /api/public/media/{key:.+}", ALL);
        p("GET /api/public/creators/{slug}", ALL);
        p("GET /api/public/verify/{code}", ALL);
        p("GET /api/public/quizzes/{slug}", ALL);
        p("GET /api/public/quizzes", ALL);
        p("GET /api/public/home/quizzes", ALL);
        p("GET /api/public/payments/config", ALL);
        p("GET /api/public/learning", ALL);
        p("GET /api/public/learning/home", ALL);
        p("GET /api/public/learning/{kind}/{slug}", ALL);
        p("GET /api/learning/feed", AUTH);
        p("GET /api/learning/items/{id}/download", ALL);
        p("GET /api/learning/items/{id}/cover", ALL);
        p("GET /api/categories/tree", ALL);
        p("GET /quiz/{slug}", ALL);
        p("GET /creator/{slug}", ALL);
        p("GET /explore", ALL);
        p("GET /learn", ALL);
        p("GET /learn/{list}", ALL);
        p("GET /learn/{kind}/{slug}", ALL);
        p("GET /sitemap.xml", ALL);
        p("GET /robots.txt", ALL);
        p("POST /api/payments/stripe/webhook", ALL);   // public by design: the gateway signature is the credential (checked below)
        p("GET /error", ALL);
        p("POST /error", ALL);
        p("PUT /error", ALL);
        p("DELETE /error", ALL);
        p("PATCH /error", ALL);
        p("HEAD /error", ALL);
        p("OPTIONS /error", ALL);

        // ---- exam engine, results, certificates (the person's own; ownership is checked per object, see the tenant tests)
        p("POST /api/attempts", AUTH);
        p("GET /api/attempts/{id}", AUTH);
        p("PUT /api/attempts/{id}/answers/{questionId}", AUTH);
        p("PUT /api/attempts/{id}/answers", AUTH);
        p("POST /api/attempts/{id}/events", AUTH);
        p("POST /api/attempts/{id}/submit", AUTH);
        p("GET /api/attempts/{id}/result-card", AUTH);
        p("GET /api/attempts/{id}/result-card.pdf", AUTH);
        p("GET /api/attempts/{id}/review", AUTH);
        p("GET /api/certificates/{id}.pdf", AUTH);

        // ---- payments (buyer side), dashboards, reports, exports
        p("POST /api/quizzes/{quizId}/checkout", AUTH);
        p("POST /api/payments/demo/{ref}/complete", AUTH);
        p("GET /api/payments/{ref}", AUTH);
        p("GET /api/payments/{ref}/receipt.pdf", AUTH);
        p("POST /api/payments/{ref}/refund-requests", AUTH);
        p("GET /api/dashboards", AUTH);
        p("GET /api/dashboards/{type}", AUTH);
        p("GET /api/reports", AUTH);
        p("GET /api/reports/{key}", AUTH);
        p("GET /api/reports/{key}/export", AUTH);
        // the pick lists of the report filters: every signed-in person may ask; the service scopes each list like the reports (ReportLookupsIntegrationTest)
        p("GET /api/reports/lookups/organisations", AUTH);
        p("GET /api/reports/lookups/departments", AUTH);
        p("GET /api/reports/lookups/teachers", AUTH);
        p("GET /api/reports/lookups/quizzes", AUTH);
        p("GET /api/reports/lookups/students", AUTH);
        p("GET /api/exports", AUTH);
        p("GET /api/exports/{id}", AUTH);
        p("GET /api/exports/{id}/download", AUTH);

        // ---- legacy quiz / question / category / result API (kept working; reading for signed-in people, writing for the platform admin)
        p("GET /api/category/", AUTH);
        p("POST /api/category/", PADM);
        p("GET /api/category/{categoryId}", AUTH);
        p("PUT /api/category/{categoryId}", PADM);
        p("DELETE /api/category/{categoryId}", PADM);
        p("GET /api/quiz/", AUTH);
        p("POST /api/quiz/", PADM);
        p("GET /api/quiz/{quizId}", AUTH);
        p("GET /api/quiz/ [catId]", AUTH);
        p("PUT /api/quiz/{quizId}", PADM);
        p("DELETE /api/quiz/{quizId}", PADM);
        p("GET /api/question/", AUTH);
        p("POST /api/question/", PADM);
        p("GET /api/question/{questionId}", AUTH);
        p("GET /api/question/ [quizId]", AUTH);
        p("PUT /api/question/{questionId}", PADM);
        p("DELETE /api/question/{questionId}", PADM);
        p("POST /api/quizResult/submit [quizId]", USERAUTH);
        p("GET /api/quizResult/ [userId]", AUTH);
        p("GET /api/quizResult/all", PADM);

        // ---- platform admin
        for (String e : List.of(
                "POST /api/admin/organisations", "GET /api/admin/organisations", "GET /api/admin/organisations/{id}",
                "POST /api/admin/organisations/{id}/approve", "POST /api/admin/organisations/{id}/reject",
                "POST /api/admin/organisations/{id}/suspend", "POST /api/admin/organisations/{id}/reactivate",
                "GET /api/admin/users", "POST /api/admin/users/{id}/suspend", "POST /api/admin/users/{id}/reactivate",
                "PUT /api/admin/users/{id}/platform-roles", "GET /api/admin/audit-log",
                "GET /api/admin/creators", "POST /api/admin/creators/{id}/suspend", "POST /api/admin/creators/{id}/reactivate",
                "GET /api/admin/departments", "GET /api/admin/teachers", "GET /api/admin/students",
                "GET /api/admin/emails", "GET /api/admin/emails/config", "GET /api/admin/emails/{id}", "POST /api/admin/emails/{id}/retry",
                "POST /api/admin/emails/{id}/cancel", "POST /api/admin/emails/test", "GET /api/admin/dev-mailbox", "GET /api/admin/dev-mailbox/{id}",
                "GET /api/admin/email-templates", "GET /api/admin/email-templates/{key}", "PUT /api/admin/email-templates/{key}",
                "DELETE /api/admin/email-templates/{key}", "POST /api/admin/email-templates/{key}/preview", "GET /api/admin/email-templates/{key}/history",
                "GET /api/admin/featured-quizzes", "GET /api/admin/featured-quizzes/candidates", "PUT /api/admin/featured-quizzes",
                "GET /api/admin/learning/review", "GET /api/admin/learning/items", "GET /api/admin/learning/items/{id}",
                "POST /api/admin/learning/{id}/approve", "POST /api/admin/learning/{id}/reject", "POST /api/admin/learning/{id}/take-down",
                "POST /api/admin/learning/{id}/restore", "GET /api/admin/learning/settings", "PUT /api/admin/learning/settings",
                "POST /api/admin/media", "GET /api/admin/media",
                "GET /api/admin/notification-settings", "PUT /api/admin/notification-settings",
                "GET /api/admin/payments", "GET /api/admin/payments/export.csv", "GET /api/admin/payments/{ref}", "POST /api/admin/payments/{ref}/refund",
                "GET /api/admin/refunds", "POST /api/admin/refunds/{id}/approve", "POST /api/admin/refunds/{id}/reject",
                "GET /api/admin/finance/summary", "GET /api/admin/settlements",
                "GET /api/admin/commission/default", "PUT /api/admin/commission/default", "GET /api/admin/commission/creators",
                "GET /api/admin/commission/creators/{userId}", "PUT /api/admin/commission/creators/{userId}", "DELETE /api/admin/commission/creators/{userId}",
                "GET /api/admin/platform-settings", "PUT /api/admin/platform-settings",
                "GET /api/admin/quizzes", "GET /api/admin/quizzes/{id}",
                "GET /api/admin/site-content/{page}", "PUT /api/admin/site-content/{page}/{section}", "POST /api/admin/site-content/{page}/{section}/publish",
                "GET /api/admin/site-content/{page}/{section}/history", "POST /api/admin/site-content/{page}/{section}/restore/{version}",
                "GET /api/admin/categories/tree", "POST /api/admin/categories", "PUT /api/admin/categories/{id}",
                "POST /api/admin/categories/{id}/archive", "POST /api/admin/categories/{id}/restore",
                "GET /api/admin/contact-messages", "PATCH /api/admin/contact-messages/{id}",
                "GET /api/admin/grade-scale/default", "PUT /api/admin/grade-scale/default")) {
            p(e, PADM);
        }

        // ---- individual creator workspace
        for (String e : List.of("GET /api/creator/profile", "PUT /api/creator/profile", "PUT /api/creator/slug", "POST /api/creator/media",
                "GET /api/creator/media", "GET /api/creator/earnings/summary", "GET /api/creator/earnings", "GET /api/creator/payout-account",
                "POST /api/creator/payout-account/onboarding-link")) {
            p(e, CREATOR);
        }

        // ---- learning studio (everybody who may author)
        for (String e : List.of("POST /api/learning/items", "GET /api/learning/items", "GET /api/learning/items/{id}", "PUT /api/learning/items/{id}",
                "DELETE /api/learning/items/{id}", "POST /api/learning/items/{id}/submit", "POST /api/learning/items/{id}/publish",
                "POST /api/learning/items/{id}/unpublish", "POST /api/learning/items/{id}/archive", "POST /api/learning/items/{id}/unarchive",
                "POST /api/learning/items/{id}/draft", "POST /api/learning/items/{id}/revision/discard", "PUT /api/learning/items/{id}/file",
                "DELETE /api/learning/items/{id}/cover", "PUT /api/learning/items/{id}/cover")) {
            p(e, STAFF);
        }

        // ---- college and workspace: quizzes, questions, attempts, results, certificates (staff of every kind)
        for (String e : List.of("GET /api/org/quizzes", "GET /api/org/quizzes/public-slug-available", "POST /api/org/quizzes", "GET /api/org/quizzes/{id}",
                "PUT /api/org/quizzes/{id}", "PUT /api/org/quizzes/{id}/public-slug", "POST /api/org/quizzes/{id}/duplicate",
                "GET /api/org/quizzes/{id}/questions", "PUT /api/org/quizzes/{id}/questions", "POST /api/org/quizzes/{id}/questions/new",
                "POST /api/org/quizzes/{id}/publish", "POST /api/org/quizzes/{id}/unpublish", "POST /api/org/quizzes/{id}/archive",
                "POST /api/org/quizzes/{id}/restore",
                "GET /api/org/questions", "POST /api/org/questions", "GET /api/org/questions/{id}", "PUT /api/org/questions/{id}",
                "POST /api/org/questions/{id}/archive", "POST /api/org/questions/{id}/duplicate", "GET /api/org/questions/export.csv",
                "GET /api/org/questions/import/template", "POST /api/org/questions/import", "GET /api/org/questions/import",
                "GET /api/org/questions/import/{id}", "GET /api/org/questions/import/{id}/rows", "GET /api/org/questions/import/{id}/errors.csv",
                "POST /api/org/questions/import/{id}/commit", "POST /api/org/questions/import/{id}/cancel",
                "GET /api/org/quizzes/{quizId}/attempts", "GET /api/org/quizzes/{quizId}/attempts/live", "POST /api/org/quizzes/{quizId}/results/publish",
                "GET /api/org/attempts/{id}", "PUT /api/org/attempts/{id}/answers/{questionId}/evaluation",
                "GET /api/org/quizzes/{quizId}/results/summary", "GET /api/org/quizzes/{quizId}/results.csv", "GET /api/org/students/{userId}/results",
                "POST /api/org/attempts/{id}/certificate", "POST /api/org/quizzes/{quizId}/certificates", "POST /api/org/certificates/{id}/revoke",
                "GET /api/org/grade-scale", "PUT /api/org/grade-scale", "DELETE /api/org/grade-scale")) {
            p(e, e.contains("grade-scale") ? STAFF.replace("T", "") : STAFF);
        }
        // assignments of a quiz to departments: college people only (a creator has no departments)
        p("GET /api/org/quizzes/{id}/assignments", CT);
        p("POST /api/org/quizzes/{id}/assignments", CT);
        p("DELETE /api/org/quizzes/{id}/assignments/{assignmentId}", CT);

        // ---- college: profile, departments, members, imports, media, e-mail log
        p("GET /api/org/profile", ORGANY);
        p("PUT /api/org/profile", CADM);
        p("GET /api/org/departments", ORGANY);
        for (String e : List.of("POST /api/org/departments", "PUT /api/org/departments/{id}", "POST /api/org/departments/{id}/archive",
                "POST /api/org/departments/{id}/regenerate-code", "POST /api/org/members", "POST /api/org/members/{membershipId}/approve",
                "POST /api/org/members/{membershipId}/reject", "POST /api/org/members/{membershipId}/suspend",
                "POST /api/org/members/{membershipId}/reactivate", "POST /api/org/members/{membershipId}/remove", "GET /api/org/members/{membershipId}",
                "PUT /api/org/members/{membershipId}", "PUT /api/org/members/{membershipId}/departments", "GET /api/org/audit-log",
                "GET /api/org/emails", "GET /api/org/imports/template", "POST /api/org/imports", "GET /api/org/imports", "GET /api/org/imports/{id}",
                "GET /api/org/imports/{id}/rows", "GET /api/org/imports/{id}/errors.csv", "POST /api/org/imports/{id}/commit",
                "POST /api/org/imports/{id}/cancel", "GET /api/org/imports/{id}/credentials.csv", "POST /api/org/members/bulk",
                "PUT /api/org/logo", "DELETE /api/org/logo")) {
            p(e, CADM);
        }
        p("GET /api/org/members", CT);
        p("POST /api/org/media", CT);
        p("GET /api/org/media", CT);
    }

    /** How a caller is named in messages. */
    static final String[] NAMES = {"anonymous", "user", "student", "teacher", "college admin", "creator", "platform admin"};
    static final String LETTERS = "AUSTCRP";

    @Autowired @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping handlerMapping;

    String[] tokens; // by LETTERS index; null for anonymous

    private void callers() throws Exception {
        if (tokens != null) return;
        College college = newCollege();
        Member teacher = member(college, "TEACHER");
        Member student = member(college, "STUDENT");
        Person user = registerUser();
        Creator creator = newCreator();
        tokens = new String[]{null, user.token(), student.token(), teacher.token(), college.admin().token(), creator.token(), adminToken};
    }

    @org.junit.jupiter.api.BeforeAll
    @org.junit.jupiter.api.AfterAll
    void clearQueuedMails() {
        jdbc.update("delete from email_outbox where status = 'QUEUED' and created_at > now() - interval '1 hour'");
    }

    /** "GET /api/question/ [quizId]" for every mapped endpoint (HEAD and OPTIONS of a GET are the same endpoint). */
    Map<String, RequestMappingInfo> mapped() {
        Map<String, RequestMappingInfo> out = new TreeMap<>();
        handlerMapping.getHandlerMethods().keySet().forEach(info -> {
            Set<String> patterns = info.getPathPatternsCondition() == null ? Set.of() : info.getPathPatternsCondition().getPatternValues();
            Set<String> methods = new TreeSet<>();
            info.getMethodsCondition().getMethods().forEach(m -> methods.add(m.name()));
            if (methods.isEmpty()) methods.addAll(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS"));
            List<String> params = new ArrayList<>();
            info.getParamsCondition().getExpressions().forEach(x -> params.add(x.getName()));
            java.util.Collections.sort(params);
            for (String pattern : patterns) {
                for (String m : methods) out.put(m + " " + pattern + (params.isEmpty() ? "" : " [" + String.join(",", params) + "]"), info);
            }
        });
        return out;
    }

    @Test
    void everyMappedEndpointHasAWrittenDownAccessPolicy() {
        Set<String> mappedKeys = mapped().keySet();
        Set<String> missing = new TreeSet<>(mappedKeys);
        missing.removeAll(POLICY.keySet());
        Set<String> stale = new TreeSet<>(POLICY.keySet());
        stale.removeAll(mappedKeys);
        assertThat(missing).as("endpoints with no entry in AccessMatrixIntegrationTest.POLICY: add one, saying who may call it").isEmpty();
        assertThat(stale).as("entries of POLICY that no longer match an endpoint").isEmpty();
        for (String allowed : POLICY.values()) assertThat(allowed).matches("[AUSTCRP]*");
    }

    private static final Pattern VAR = Pattern.compile("\\{(\\w+)(?::[^}]*)?}");

    /** The URL to call: numbers for ids (a made-up one, so nothing real is touched), a word for everything else. */
    static String urlOf(String key) {
        String path = key.substring(key.indexOf(' ') + 1);
        String query = "";
        int bracket = path.indexOf(" [");
        if (bracket > 0) {
            StringBuilder q = new StringBuilder("?");
            for (String name : path.substring(bracket + 2, path.length() - 1).split(",")) q.append(name).append("=999999999&");
            query = q.substring(0, q.length() - 1);
            path = path.substring(0, bracket);
        }
        Matcher m = VAR.matcher(path);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String name = m.group(1);
            boolean number = name.equals("id") || name.endsWith("Id") || name.equals("version");
            m.appendReplacement(out, number ? "999999999" : name.equals("key") && path.contains("/api/public/media") ? "none.png" : "x");
        }
        m.appendTail(out);
        return out + query;
    }

    private MockHttpServletRequestBuilder build(String key, String token) {
        String method = key.substring(0, key.indexOf(' '));
        String url = urlOf(key);
        MockHttpServletRequestBuilder b;
        boolean upload = false;
        RequestMappingInfo info = mapped().get(key);
        if (info != null && info.getConsumesCondition().getExpressions().stream().anyMatch(x -> x.getMediaType().getType().equals("multipart"))) upload = true;
        if (upload) {
            b = multipart(HttpMethod.valueOf(method), java.net.URI.create(url)).file(new MockMultipartFile("file", "x.txt", "text/plain", "x".getBytes(StandardCharsets.UTF_8)));
        } else {
            b = request(HttpMethod.valueOf(method), java.net.URI.create(url));
            if (!method.equals("GET") && !method.equals("HEAD") && !method.equals("OPTIONS")) b.contentType(MediaType.APPLICATION_JSON).content("{}");
        }
        if (token != null) b.header("Authorization", "Bearer " + token);
        return b;
    }

    @Test
    void everyCallerGetsExactlyWhatThePolicySays() throws Exception {
        callers();
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        for (String key : POLICY.keySet()) {
            if (key.startsWith("OPTIONS ") || key.startsWith("HEAD ")) continue; // answered by the CORS filter / the GET handler
            String allowed = POLICY.get(key);
            for (int i = 0; i < LETTERS.length(); i++) {
                boolean mayCall = allowed.indexOf(LETTERS.charAt(i)) >= 0;
                var res = mvc.perform(build(key, tokens[i])).andReturn().getResponse();
                int status = res.getStatus();
                String body = res.getContentAsString(StandardCharsets.UTF_8);
                checked++;
                boolean denied = status == 401 || (status == 403 && body.contains("\"FORBIDDEN\""));
                if (mayCall && denied) wrong.add(key + " as " + NAMES[i] + ": should be allowed but got " + status);
                if (!mayCall && i == 0 && status != 401) wrong.add(key + " as anonymous: should be 401 but got " + status);
                if (!mayCall && i > 0 && status != 403) wrong.add(key + " as " + NAMES[i] + ": should be 403 but got " + status);
            }
        }
        assertThat(checked).isGreaterThan(1000);
        assertThat(wrong).as("access policy violations").isEmpty();
    }

    @Test
    void anythingNotMappedIsClosedToEveryone() throws Exception {
        callers();
        for (String url : List.of("/api/does-not-exist", "/actuator", "/actuator/env", "/actuator/heapdump", "/actuator/health", "/h2-console",
                "/v3/api-docs", "/swagger-ui.html", "/media/secret.png", "/admin")) {
            for (int i = 0; i < tokens.length; i++) {
                MockHttpServletRequestBuilder b = request(HttpMethod.GET, java.net.URI.create(url));
                if (tokens[i] != null) b.header("Authorization", "Bearer " + tokens[i]);
                int status = mvc.perform(b).andReturn().getResponse().getStatus();
                assertThat(status).as("GET %s as %s is refused before routing", url, NAMES[i]).isEqualTo(i == 0 ? 401 : 403);
            }
        }
    }
}
