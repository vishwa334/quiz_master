package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImportStatusTest {

    @Test
    void onlyPreviewedMovesAndOnlyToTheThreeFinalStates() {
        for (ImportStatus from : ImportStatus.values()) {
            for (ImportStatus to : ImportStatus.values()) {
                boolean legal = from == ImportStatus.PREVIEWED && to != ImportStatus.PREVIEWED;
                assertThat(from.canMoveTo(to)).as(from + " -> " + to).isEqualTo(legal);
                if (!legal) assertThatThrownBy(() -> from.requireMoveTo(to)).isInstanceOf(ConflictException.class);
            }
        }
    }

    @Test
    void importPastItsWindowCannotBeCommitted() {
        MemberImport imp = new MemberImport();
        imp.setExpiresAt(Instant.now().minusSeconds(5));
        assertThat(imp.isPastExpiry(Instant.now())).isTrue();
        assertThatThrownBy(() -> imp.requireNotPastExpiry(Instant.now())).isInstanceOf(ConflictException.class);
        imp.setExpiresAt(Instant.now().plusSeconds(60));
        imp.requireNotPastExpiry(Instant.now());
    }
}
