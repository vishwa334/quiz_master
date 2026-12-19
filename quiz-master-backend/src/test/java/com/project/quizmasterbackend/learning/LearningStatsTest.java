package com.project.quizmasterbackend.learning;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LearningStatsTest {

    final AtomicLong now = new AtomicLong(1_000_000);
    final LearningStats stats = new LearningStats(null, 30 * 60_000L, now::get);

    @Test
    void aPersonCountsOncePerItemInsideTheWindow() {
        assertThat(stats.firstInWindow("1|u7")).isTrue();
        assertThat(stats.firstInWindow("1|u7")).isFalse();
        assertThat(stats.firstInWindow("2|u7")).isTrue();   // another item
        assertThat(stats.firstInWindow("1|u8")).isTrue();   // another person
        now.addAndGet(29 * 60_000L);
        assertThat(stats.firstInWindow("1|u7")).isFalse();
        now.addAndGet(60_000L);
        assertThat(stats.firstInWindow("1|u7")).isTrue();   // the window is over
        assertThat(stats.firstInWindow("1|u7")).isFalse();
    }

    @Test
    void searchCursorsMustMatchTheSortAndBeNumeric() {
        assertThat(LearningSearch.parse("L.123.45", 'L')).containsExactly("123", "45");
        assertThat(LearningSearch.parse("P.9.4", 'P')).containsExactly("9", "4");
        for (String bad : new String[]{"P.1.2", "L.1", "L.a.2", "L.1.b", "LL.1.2", "", "L.1.2.3", "x"}) {
            assertThatThrownBy(() -> LearningSearch.parse(bad, 'L')).as(bad).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
