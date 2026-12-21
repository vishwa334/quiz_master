package com.project.quizmasterbackend.support;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CreatorSlugsTest {

    @Test
    void acceptsLowercaseLettersDigitsAndSingleHyphens() {
        for (String ok : new String[]{"abc", "priya-maths", "a1b", "x-y-z", "2026", "a".repeat(40)}) {
            assertThat(CreatorSlugs.formatProblem(ok)).as(ok).isNull();
        }
    }

    @Test
    void rejectsBadFormat() {
        for (String bad : new String[]{"ab", "a".repeat(41), "-abc", "abc-", "a--b", "ab_c", "ab c", "abC", "ab.c", "", "caf\u00e9", "a/b"}) {
            assertThat(CreatorSlugs.formatProblem(bad)).as(bad).isEqualTo(CreatorSlugs.Problem.INVALID);
        }
        assertThat(CreatorSlugs.formatProblem(null)).isEqualTo(CreatorSlugs.Problem.INVALID);
    }

    @Test
    void everyReservedWordIsRejected() {
        assertThat(CreatorSlugs.RESERVED).hasSize(30).contains("admin", "api", "become-a-creator", "college-registration",
                "refund-policy", "quizmaster", "www");
        for (String word : CreatorSlugs.RESERVED) {
            assertThat(CreatorSlugs.formatProblem(word)).as(word).isEqualTo(CreatorSlugs.Problem.RESERVED);
        }
        // a reserved word inside a longer link is fine
        assertThat(CreatorSlugs.formatProblem("admin-maths")).isNull();
    }

    @Test
    void normaliseTrimsAndLowercases() {
        assertThat(CreatorSlugs.normalise("  Priya-Maths ")).isEqualTo("priya-maths");
        assertThat(CreatorSlugs.normalise(null)).isNull();
    }

    @Test
    void suggestionComesFromTheNameAndSkipsTakenAndReservedLinks() {
        assertThat(CreatorSlugs.suggest("Priya Sharma", s -> false)).isEqualTo("priya-sharma");
        assertThat(CreatorSlugs.suggest("  Dr. A.P.J. Abdul  Kalam!! ", s -> false)).isEqualTo("dr-a-p-j-abdul-kalam");
        Set<String> taken = Set.of("priya-sharma", "priya-sharma-2");
        assertThat(CreatorSlugs.suggest("Priya Sharma", taken::contains)).isEqualTo("priya-sharma-3");
        // reserved words are never suggested
        assertThat(CreatorSlugs.suggest("Admin", s -> false)).isEqualTo("admin-2");
        assertThat(CreatorSlugs.suggest("Quizzes", s -> false)).isEqualTo("quizzes-2");
    }

    @Test
    void suggestionAlwaysFitsTheRules() {
        for (String name : new String[]{"", "  ", "A", "ab", "\u00dc\u00f1\u00ed", "!!!", "x".repeat(300), "a-".repeat(60)}) {
            String s = CreatorSlugs.suggest(name, x -> false);
            assertThat(CreatorSlugs.formatProblem(s)).as("'%s' -> %s", name, s).isNull();
        }
        String longName = "x".repeat(60);
        String s = CreatorSlugs.suggest(longName, x -> x.equals("x".repeat(40)));
        assertThat(s).hasSize(40).endsWith("-2");
        assertThat(CreatorSlugs.formatProblem(s)).isNull();
    }

    @Test
    void changeIsAllowedWhenNeverChanged() {
        assertThat(CreatorSlugs.canChange(null, LocalDate.of(2026, 12, 18))).isTrue();
        assertThat(CreatorSlugs.nextChangeDate(null)).isNull();
    }

    @Test
    void changeNeedsThirtyWholeUtcDays() {
        Instant changed = Instant.parse("2026-12-18T23:59:00Z");
        assertThat(CreatorSlugs.nextChangeDate(changed)).isEqualTo(LocalDate.of(2027, 1, 17));
        assertThat(CreatorSlugs.canChange(changed, LocalDate.of(2026, 12, 18))).isFalse();
        assertThat(CreatorSlugs.canChange(changed, LocalDate.of(2027, 1, 16))).isFalse();
        assertThat(CreatorSlugs.canChange(changed, LocalDate.of(2027, 1, 17))).isTrue();
        assertThat(CreatorSlugs.canChange(changed, LocalDate.of(2027, 3, 1))).isTrue();
        // the first minute of a UTC day counts as that day
        assertThat(CreatorSlugs.nextChangeDate(Instant.parse("2026-12-19T00:00:00Z"))).isEqualTo(LocalDate.of(2027, 1, 18));
    }
}
