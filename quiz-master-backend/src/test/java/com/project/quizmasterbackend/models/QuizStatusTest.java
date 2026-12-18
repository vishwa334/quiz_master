package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The quiz state machine: every one of the nine from/to pairs, and the legacy flag kept in step. */
class QuizStatusTest {

    @Test
    void everyTransitionIsAllowedOrRefused() {
        boolean[][] allowed = {
                // to:      DRAFT  PUBLISHED ARCHIVED
                /* DRAFT */     {false, true, true},
                /* PUBLISHED */ {true, false, true},
                /* ARCHIVED */  {true, false, false},
        };
        QuizStatus[] all = QuizStatus.values();
        for (int from = 0; from < 3; from++) {
            for (int to = 0; to < 3; to++) {
                assertThat(all[from].canMoveTo(all[to])).as("%s -> %s", all[from], all[to]).isEqualTo(allowed[from][to]);
                if (!allowed[from][to]) {
                    int f = from, t = to;
                    assertThatThrownBy(() -> all[f].requireMoveTo(all[t])).isInstanceOf(ConflictException.class);
                }
            }
        }
    }

    @Test
    void movingKeepsThePublishedDateAndTheLegacyFlagInStep() {
        Quiz q = new Quiz();
        q.moveTo(QuizStatus.PUBLISHED);
        assertThat(q.isActive()).isTrue();
        assertThat(q.getPublishedAt()).isNotNull();
        q.moveTo(QuizStatus.DRAFT);
        assertThat(q.isActive()).isFalse();
        q.moveTo(QuizStatus.ARCHIVED);
        assertThat(q.isActive()).isFalse();
        assertThatThrownBy(() -> q.moveTo(QuizStatus.PUBLISHED)).isInstanceOf(ConflictException.class);
        q.moveTo(QuizStatus.DRAFT);
        assertThat(q.getStatus()).isEqualTo(QuizStatus.DRAFT);
    }
}
