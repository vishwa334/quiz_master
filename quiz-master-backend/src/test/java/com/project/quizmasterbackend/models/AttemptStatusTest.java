package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttemptStatusTest {

    private static final Map<AttemptStatus, Set<AttemptStatus>> LEGAL = Map.of(
            AttemptStatus.IN_PROGRESS, Set.of(AttemptStatus.SUBMITTED),
            AttemptStatus.SUBMITTED, Set.of(AttemptStatus.EVALUATED),
            AttemptStatus.EVALUATED, Set.of(AttemptStatus.PUBLISHED),
            AttemptStatus.PUBLISHED, Set.of());

    @Test
    void everyTransitionIsLegalOrRefused() {
        for (AttemptStatus from : AttemptStatus.values()) {
            for (AttemptStatus to : AttemptStatus.values()) {
                boolean legal = LEGAL.get(from).contains(to);
                assertThat(from.canMoveTo(to)).as("%s -> %s", from, to).isEqualTo(legal);
                if (legal) from.requireMoveTo(to);
                else assertThatThrownBy(() -> from.requireMoveTo(to)).isInstanceOf(ConflictException.class);
            }
        }
    }

    @Test
    void anAttemptMovesOnlyForwardAndPublishedIsFinal() {
        QuizAttempt a = new QuizAttempt();
        assertThat(a.running()).isTrue();
        a.moveTo(AttemptStatus.SUBMITTED);
        assertThat(a.running()).isFalse();
        assertThatThrownBy(() -> a.moveTo(AttemptStatus.IN_PROGRESS)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> a.moveTo(AttemptStatus.PUBLISHED)).isInstanceOf(ConflictException.class);
        a.moveTo(AttemptStatus.EVALUATED);
        a.moveTo(AttemptStatus.PUBLISHED);
        assertThatThrownBy(() -> a.moveTo(AttemptStatus.EVALUATED)).isInstanceOf(ConflictException.class);
    }

    @Test
    void onlyWarningSignsCountAsIntegrityEvents() {
        assertThat(AttemptEventType.TAB_HIDDEN.integrity()).isTrue();
        assertThat(AttemptEventType.FULLSCREEN_EXIT.integrity()).isTrue();
        assertThat(AttemptEventType.PRINT_SCREEN.integrity()).isTrue();
        assertThat(AttemptEventType.TAB_VISIBLE.integrity()).isFalse();
        assertThat(AttemptEventType.FULLSCREEN_ENTER.integrity()).isFalse();
        assertThat(AttemptEventType.RESUMED.integrity()).isFalse();
    }
}
