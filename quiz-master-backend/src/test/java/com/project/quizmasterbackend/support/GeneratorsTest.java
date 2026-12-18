package com.project.quizmasterbackend.support;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class GeneratorsTest {

    // ---- slug

    @Test
    void slugIsLowerCaseWithDashes() {
        assertThat(SlugGenerator.slugify("St. Xavier's College, Pune")).isEqualTo("st-xavier-s-college-pune");
        assertThat(SlugGenerator.slugify("  ABC   Institute  ")).isEqualTo("abc-institute");
        assertThat(SlugGenerator.slugify("Tech 2026")).isEqualTo("tech-2026");
    }

    @Test
    void slugOfSymbolsOnlyFallsBack() {
        assertThat(SlugGenerator.slugify("!!!")).isEqualTo("org");
        assertThat(SlugGenerator.slugify(null)).isEqualTo("org");
    }

    @Test
    void slugClashGetsNumericSuffix() {
        Set<String> taken = new HashSet<>(Set.of("acme", "acme-2"));
        assertThat(SlugGenerator.unique("Acme", taken::contains)).isEqualTo("acme-3");
        assertThat(SlugGenerator.unique("Other", taken::contains)).isEqualTo("other");
    }

    @Test
    void slugIsShortEnoughForTheColumn() {
        String slug = SlugGenerator.unique("x".repeat(500), s -> false);
        assertThat(slug.length()).isLessThanOrEqualTo(100);
    }

    // ---- join code

    @Test
    void joinCodeHasEightCharsFromTheAllowedAlphabet() {
        for (int i = 0; i < 500; i++) {
            String code = JoinCodeGenerator.generate();
            assertThat(code).hasSize(8);
            assertThat(code).matches("[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{8}");
        }
        assertThat(JoinCodeGenerator.ALPHABET).doesNotContain("0", "O", "1", "I");
    }

    @Test
    void joinCodesAreNotRepeated() {
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < 1000; i++) codes.add(JoinCodeGenerator.generate());
        assertThat(codes.size()).isGreaterThan(995);
    }

    @Test
    void uniqueJoinCodeSkipsExistingOnes() {
        int[] calls = {0};
        String code = JoinCodeGenerator.unique(c -> ++calls[0] < 3);
        assertThat(calls[0]).isEqualTo(3);
        assertThat(code).hasSize(8);
    }

    // ---- temporary password

    @Test
    void temporaryPasswordIs16LettersAndDigits() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String pw = TempPasswordGenerator.generate();
            assertThat(pw).hasSize(16).matches("[A-Za-z0-9]{16}");
            seen.add(pw);
        }
        assertThat(seen).hasSize(200);
    }

    // ---- cursor paging

    @Test
    void limitDefaultsAndIsBounded() {
        assertThat(CursorPaging.limit(null)).isEqualTo(20);
        assertThat(CursorPaging.limit(1)).isEqualTo(1);
        assertThat(CursorPaging.limit(100)).isEqualTo(100);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> CursorPaging.limit(0)).isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> CursorPaging.limit(101)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pageCutsTheExtraRowAndSetsNextCursor() {
        var more = CursorPaging.page(java.util.List.of(9L, 8L, 7L), 2, id -> id, rows -> rows);
        assertThat(more.items()).containsExactly(9L, 8L);
        assertThat(more.nextCursor()).isEqualTo(8L);
        var last = CursorPaging.page(java.util.List.of(9L, 8L), 2, id -> id, rows -> rows);
        assertThat(last.items()).containsExactly(9L, 8L);
        assertThat(last.nextCursor()).isNull();
    }
}
