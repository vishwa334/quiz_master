package com.project.quizmasterbackend.apisec;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Rules of spec 5.1 to 5.3 beyond the listed cases (those are in QmSecVectorsTest). */
class CanonicalizerTest {

    static void rejectsPath(String raw) {
        assertThatThrownBy(() -> Canonicalizer.path(raw)).as(raw).isInstanceOfSatisfying(SecException.class, e -> assertThat(e.secCode()).isEqualTo(SecCode.SEC_ENVELOPE_INVALID));
    }

    static void rejectsQuery(String raw) {
        assertThatThrownBy(() -> Canonicalizer.query(raw)).as(raw).isInstanceOfSatisfying(SecException.class, e -> assertThat(e.secCode()).isEqualTo(SecCode.SEC_ENVELOPE_INVALID));
    }

    @Test
    void methodsAreTheFiveAllowedUpperCaseOnes() {
        for (String m : new String[]{"GET", "POST", "PUT", "PATCH", "DELETE"}) assertThat(Canonicalizer.method(m)).isEqualTo(m);
        for (String m : new String[]{"get", "HEAD", "OPTIONS", "TRACE", "", null}) {
            assertThatThrownBy(() -> Canonicalizer.method(m)).isInstanceOf(SecException.class);
        }
    }

    @Test
    void pathKeepsAllowedCharactersAndEncodesTheRestInUpperCaseHex() {
        assertThat(Canonicalizer.path("/a/b!$&'()*+,;=:@c")).isEqualTo("/a/b!$&'()*+,;=:@c");
        assertThat(Canonicalizer.path("/a b")).isEqualTo("/a%20b");
        assertThat(Canonicalizer.path("/a%20b")).isEqualTo("/a%20b");
        assertThat(Canonicalizer.path("/a%2fb".replace("%2f", "%41"))).isEqualTo("/aAb");
        assertThat(Canonicalizer.path("/q\"<>^`{|}\\".replace("\\", ""))).isEqualTo("/q%22%3C%3E%5E%60%7B%7C%7D");
        assertThat(Canonicalizer.path("/caf\u00e9")).isEqualTo("/caf%C3%A9");
        assertThat(Canonicalizer.path("/")).isEqualTo("/");
        assertThat(Canonicalizer.path("/x/")).isEqualTo("/x/");
        assertThat(Canonicalizer.path("/Api/CaseKept")).isEqualTo("/Api/CaseKept");
        assertThat(Canonicalizer.path("/a%7Eb%2D%2e%5f")).isEqualTo("/a~b-._");
    }

    @Test
    void pathRejectsTraversalEncodedSeparatorsNulBadHexAndOtherShapes() {
        rejectsPath("/api/x/%2E%2E/y");
        rejectsPath("/api/x/./y");
        rejectsPath("/api/x/../y");
        rejectsPath("/api/x/%5c");
        rejectsPath("/api/x/%5C");
        rejectsPath("/api/x/%2f");
        rejectsPath("/api/x/%00");
        rejectsPath("/api/x/%");
        rejectsPath("/api/x/%4");
        rejectsPath("/api/x/%g1");
        rejectsPath("/api//x");
        rejectsPath("//x");
        rejectsPath("");
        rejectsPath(null);
        rejectsPath("x");
        rejectsPath("/api/x?y");
        rejectsPath("/api/x#y");
        rejectsPath("/" + "a".repeat(2048));
        assertThat(Canonicalizer.path("/" + "a".repeat(2047))).hasSize(2048);
    }

    @Test
    void queryDecodesFormEncodingSortsByBytesAndKeepsDuplicates() {
        assertThat(Canonicalizer.query("")).isEqualTo("-");
        assertThat(Canonicalizer.query("&")).isEqualTo("-");
        assertThat(Canonicalizer.query("a=b+c")).isEqualTo("a=b%20c");
        assertThat(Canonicalizer.query("a=b%2Bc")).isEqualTo("a=b%2Bc");
        assertThat(Canonicalizer.query("B=1&a=2&_=3&1=4")).isEqualTo("1=4&B=1&_=3&a=2");        // ASCII byte order: digits, upper case, underscore, lower case
        assertThat(Canonicalizer.query("a=2&a=1&a=")).isEqualTo("a=&a=1&a=2");
        assertThat(Canonicalizer.query("%E2%9C%93=%F0%9F%98%80")).isEqualTo("%E2%9C%93=%F0%9F%98%80");
        assertThat(Canonicalizer.query("a=~._-")).isEqualTo("a=~._-");
        assertThat(Canonicalizer.query("a b=c d")).isEqualTo("a%20b=c%20d");
        assertThat(Canonicalizer.query("=x")).isEqualTo("=x");
    }

    @Test
    void queryRejectsBadHexAndInvalidUtf8() {
        rejectsQuery("a=%");
        rejectsQuery("a=%4");
        rejectsQuery("a=%zz");
        rejectsQuery("%ff=1");
        rejectsQuery("a=%C3");          // truncated two-byte sequence
        rejectsQuery("a=%C0%AF");       // overlong encoding
        rejectsQuery("a=%ED%A0%80");    // a surrogate half
    }
}
