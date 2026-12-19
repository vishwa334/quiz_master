package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.exceptions.ConflictException;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static com.project.quizmasterbackend.learning.LearningStatus.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LearningStatusTest {

    @Test
    void theAllowedMovesAreExactlyThoseOfTheStateMachine() {
        assertThat(DRAFT.allowedNext()).containsExactlyInAnyOrder(IN_REVIEW, PUBLISHED, ARCHIVED);
        assertThat(IN_REVIEW.allowedNext()).containsExactlyInAnyOrder(PUBLISHED, REJECTED, DRAFT, ARCHIVED);
        assertThat(PUBLISHED.allowedNext()).containsExactlyInAnyOrder(UNPUBLISHED, ARCHIVED);
        assertThat(REJECTED.allowedNext()).containsExactlyInAnyOrder(DRAFT, ARCHIVED);
        assertThat(UNPUBLISHED.allowedNext()).containsExactlyInAnyOrder(DRAFT, PUBLISHED, IN_REVIEW, ARCHIVED);
        assertThat(ARCHIVED.allowedNext()).containsExactly(DRAFT);
        assertThat(TAKEN_DOWN.allowedNext()).isEmpty(); // only the admin's restore leaves it
    }

    @Test
    void noStatusMovesToItselfOrIntoTakenDownByTheAuthorSide() {
        for (LearningStatus s : values()) {
            assertThat(s.canMoveTo(s)).as(s.name()).isFalse();
            assertThat(s.canMoveTo(TAKEN_DOWN)).as(s.name()).isFalse();
        }
        assertThatThrownBy(() -> PUBLISHED.requireMoveTo(DRAFT)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> TAKEN_DOWN.requireMoveTo(PUBLISHED)).isInstanceOf(ConflictException.class);
        PUBLISHED.requireMoveTo(UNPUBLISHED);
    }

    @Test
    void takeDownAndEditingRules() {
        assertThat(EnumSet.allOf(LearningStatus.class).stream().filter(LearningStatus::canBeTakenDown))
                .containsExactlyInAnyOrder(DRAFT, IN_REVIEW, PUBLISHED, REJECTED, UNPUBLISHED);
        assertThat(EnumSet.allOf(LearningStatus.class).stream().filter(LearningStatus::editable))
                .containsExactlyInAnyOrder(DRAFT, REJECTED, UNPUBLISHED, PUBLISHED);
    }
}
