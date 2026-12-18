package com.project.quizmasterbackend.support;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class QuizSlugsTest {

    @Test
    void aClashGetsTheNextFreeNumber() {
        Set<String> taken = Set.of("algebra-basics", "algebra-basics-2");
        assertThat(QuizSlugs.unique("algebra-basics", taken::contains)).isEqualTo("algebra-basics-3");
        assertThat(QuizSlugs.unique("algebra-basics", Set.<String>of()::contains)).isEqualTo("algebra-basics");
    }

    @Test
    void publicLinksAreNormalisedAndChecked() {
        assertThat(QuizSlugs.normalise("  Algebra-Basics ")).isEqualTo("algebra-basics");
        assertThat(QuizSlugs.normalise(null)).isNull();
        for (String ok : new String[]{"abc", "a-b-c", "quiz-2026", "x".repeat(80)}) assertThat(QuizSlugs.valid(ok)).as(ok).isTrue();
        for (String bad : new String[]{"ab", "-ab", "ab-", "a--b", "A B", "a_b", "x".repeat(81)}) assertThat(QuizSlugs.valid(bad)).as(bad).isFalse();
    }
}
