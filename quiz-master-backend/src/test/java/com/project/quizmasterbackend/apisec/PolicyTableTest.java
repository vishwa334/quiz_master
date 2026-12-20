package com.project.quizmasterbackend.apisec;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The route policy table of spec 12.4: matching grammar, the exact file routes of rows 5 and 34, the autosave switch and the JSON of the key set. */
class PolicyTableTest {

    private static PolicyTable.Entry of(String method, String path) {
        return PolicyTable.match(method, path, false).orElseThrow();
    }

    @Test
    void theGrammarMatchesLiteralsStarsAndDoubleStars() {
        assertThat(PolicyTable.matches("/api/attempts/*/answers/*", "/api/attempts/91/answers/402")).isTrue();
        assertThat(PolicyTable.matches("/api/attempts/*/answers/*", "/api/attempts/91/answers")).isFalse();
        assertThat(PolicyTable.matches("/api/attempts/*", "/api/attempts/")).as("* is a non-empty segment").isFalse();
        assertThat(PolicyTable.matches("/api/public/**", "/api/public")).as("** is zero or more segments").isTrue();
        assertThat(PolicyTable.matches("/api/public/**", "/api/public/a/b/c")).isTrue();
        assertThat(PolicyTable.matches("/api/public/**", "/api/publicity")).isFalse();
        assertThat(PolicyTable.matches("/api/quizResult/", "/api/quizResult/")).as("a trailing slash is part of the path").isTrue();
        assertThat(PolicyTable.matches("/api/quizResult/", "/api/quizResult")).isFalse();
        assertThat(PolicyTable.matches("/api/Me", "/api/me")).as("case-sensitive").isFalse();
    }

    @Test
    void firstMatchWinsAndTheLastRowCatchesEverything() {
        assertThat(of("PUT", "/api/attempts/91/answers/402")).isEqualTo(new PolicyTable.Entry("PUT", "/api/attempts/*/answers/*", "ENCRYPT_SIGN", "ENCRYPT_SIGN", 1, false));
        assertThat(of("POST", "/api/attempts/91/submit").idem()).isTrue();
        assertThat(of("GET", "/api/attempts/91").res()).isEqualTo("ENCRYPT_SIGN");
        assertThat(of("GET", "/api/attempts/91/result-card.pdf").res()).as("row 16 file answer").isEqualTo("NONE");
        assertThat(of("GET", "/api/admin/payments/export.csv").res()).as("row 16 before row 27").isEqualTo("NONE");
        assertThat(of("GET", "/api/admin/payments/QP-1").req()).isEqualTo("ENCRYPT_SIGN");
        assertThat(of("GET", "/api/some/new/route").g()).as("row 35 for every other /api route").isEqualTo(2);
        assertThat(of("GET", "/api/some/new/route").req()).isEqualTo("SIGN");
        assertThat(of("GET", "/sitemap.xml")).as("row 36").isEqualTo(new PolicyTable.Entry("*", "/**", "NONE", "NONE", 3, false));
        assertThat(of("POST", "/api/org/imports").req()).isEqualTo("ENCRYPT_SIGN");
        assertThat(of("GET", "/api/org/imports/7/credentials.csv")).extracting("req", "res").containsExactly("SIGN", "NONE");
    }

    @Test
    void everyOpenRouteOfSecurityConfigIsExcluded() {
        // the permitAll routes of SecurityConfig (and the pages the server renders) must be NONE/NONE: a client without keys must reach them
        for (String[] r : new String[][]{{"POST", "/api/login"}, {"POST", "/api/register"}, {"POST", "/api/auth/forgot-password"}, {"POST", "/api/auth/reset-password"},
                {"POST", "/api/auth/verify-email"}, {"POST", "/api/public/college-applications"}, {"POST", "/api/public/contact"}, {"GET", "/api/public/contact/status"},
                {"GET", "/api/public/site-content/x"}, {"GET", "/api/public/media/x.png"}, {"GET", "/api/public/creators/x"}, {"GET", "/api/public/verify/QC-1"},
                {"GET", "/api/public/quizzes"}, {"GET", "/api/public/quizzes/x"}, {"GET", "/api/public/home/quizzes"}, {"GET", "/api/categories/tree"},
                {"GET", "/api/security/keys"}, {"GET", "/api/security/time"}, {"POST", "/api/payments/stripe/webhook"}, {"GET", "/api/public/payments/config"},
                {"GET", "/api/public/learning"}, {"GET", "/api/public/learning/home"}, {"GET", "/api/public/learning/a/b"},
                {"GET", "/api/learning/items/5/download"}, {"GET", "/api/learning/items/5/cover"},
                {"GET", "/learn"}, {"GET", "/learn/a/b"}, {"GET", "/quiz/x"}, {"GET", "/creator/x"}, {"GET", "/explore"}, {"GET", "/sitemap.xml"}, {"GET", "/robots.txt"}}) {
            assertThat(of(r[0], r[1]).req()).as("%s %s", r[0], r[1]).isEqualTo("NONE");
        }
        assertThat(of("GET", "/api/security/keys").res()).as("the key set itself is signed").isEqualTo("SIGN");
    }

    @Test
    void theDeviceEndpointsAreRows7To9() {
        assertThat(of("POST", "/api/security/devices/challenges")).extracting("req", "res", "g").containsExactly("NONE", "NONE", 3);
        assertThat(of("POST", "/api/security/devices")).extracting("req", "res", "g").containsExactly("NONE", "NONE", 3);
        assertThat(of("GET", "/api/security/devices")).extracting("req", "g").containsExactly("NONE", 3);
        assertThat(of("DELETE", "/api/security/devices/" + "0d9c8b7a-6f5e-4d3c-8b2a-190817263544")).extracting("req", "g").containsExactly("NONE", 3);
        assertThat(of("POST", "/api/security/devices/x/activate")).extracting("req", "res", "g").containsExactly("SIGN", "SIGN", 2);
        assertThat(of("POST", "/api/security/devices/x/rotate")).extracting("req", "res", "g").containsExactly("SIGN", "SIGN", 2);
        assertThat(of("GET", "/api/admin/security/devices")).extracting("req", "res", "g").as("admin view: row 35").containsExactly("SIGN", "SIGN", 2);
        assertThat(of("DELETE", "/api/admin/security/devices/x")).extracting("req", "res", "g").containsExactly("SIGN", "SIGN", 2);
    }

    @Test
    void row5ListsTheDownloadsTheBrowserOpensAsFiles() {
        for (String path : List.of("/api/exports/9/download", "/api/reports/results/export", "/api/org/imports/template", "/api/org/imports/9/errors.csv", "/api/org/quizzes/9/results.csv")) {
            assertThat(of("GET", path)).as(path).extracting("req", "res", "g").containsExactly("NONE", "NONE", 3);
        }
        assertThat(of("GET", "/api/exports/9")).as("the export status JSON stays row 35").extracting("req", "res").containsExactly("SIGN", "SIGN");
    }

    @Test
    void row34ListsTheGroup2FileAnswersAndNothingInItIsEncrypted() {
        for (String path : List.of("/api/org/questions/export.csv", "/api/org/questions/import/template", "/api/org/questions/import/4/errors.csv")) {
            assertThat(of("GET", path)).as(path).extracting("req", "res", "g").containsExactly("SIGN", "NONE", 2);
        }
        List<PolicyTable.Entry> row34 = PolicyTable.entries(false).stream().filter(e -> e.g() == 2 && PolicyTable.NONE.equals(e.res()) && e.req().equals("SIGN")).toList();
        assertThat(row34).hasSize(3).noneMatch(e -> e.req().equals("ENCRYPT_SIGN") || e.res().equals("ENCRYPT_SIGN"));
    }

    @Test
    void theAutosaveSwitchMakesTheThreeAutosaveRoutesSignOnly() {
        for (String[] r : new String[][]{{"PUT", "/api/attempts/1/answers/2"}, {"PUT", "/api/attempts/1/answers"}, {"POST", "/api/attempts/1/events"}}) {
            assertThat(PolicyTable.match(r[0], r[1], false).orElseThrow().res()).isEqualTo("ENCRYPT_SIGN");
            PolicyTable.Entry e = PolicyTable.match(r[0], r[1], true).orElseThrow();
            assertThat(e).extracting("req", "res", "g").containsExactly("SIGN", "SIGN", 1);
        }
        assertThat(PolicyTable.match("POST", "/api/attempts/1/submit", true).orElseThrow().req()).as("submit stays encrypted").isEqualTo("ENCRYPT_SIGN");
    }

    @Test
    void theJsonUsesTheShortFieldNamesOfTheSpec() {
        Map<String, Object> first = PolicyTable.json(false).get(0);
        assertThat(first.keySet()).containsExactly("m", "p", "req", "res", "g", "idem");
        assertThat(PolicyTable.json(false)).hasSize(PolicyTable.entries(false).size());
        long group1Routes = PolicyTable.entries(false).stream().filter(e -> e.g() == 1).count();
        assertThat(group1Routes).isGreaterThan(40);
    }
}
