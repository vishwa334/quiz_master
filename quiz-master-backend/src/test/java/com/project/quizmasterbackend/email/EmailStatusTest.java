package com.project.quizmasterbackend.email;

import com.project.quizmasterbackend.exceptions.ConflictException;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailStatusTest {

    private static final Map<EmailStatus, Set<EmailStatus>> LEGAL = Map.of(
            EmailStatus.QUEUED, Set.of(EmailStatus.SENDING, EmailStatus.CANCELLED),
            EmailStatus.SENDING, Set.of(EmailStatus.SENT, EmailStatus.RETRYING, EmailStatus.FAILED),
            EmailStatus.RETRYING, Set.of(EmailStatus.SENDING, EmailStatus.FAILED, EmailStatus.CANCELLED),
            EmailStatus.FAILED, Set.of(EmailStatus.QUEUED, EmailStatus.CANCELLED),
            EmailStatus.SENT, Set.of(),
            EmailStatus.CANCELLED, Set.of(),
            EmailStatus.SKIPPED_PREFERENCE, Set.of());

    @Test
    void everyTransitionIsLegalOrIllegalAsSpecified() {
        for (EmailStatus from : EmailStatus.values()) {
            for (EmailStatus to : EmailStatus.values()) {
                boolean legal = LEGAL.get(from).contains(to);
                assertThat(from.canMoveTo(to)).as("%s -> %s", from, to).isEqualTo(legal);
                if (legal) {
                    from.requireMoveTo(to);
                } else {
                    assertThatThrownBy(() -> from.requireMoveTo(to)).isInstanceOf(ConflictException.class);
                }
            }
        }
    }

    @Test
    void outboxMoveToEnforcesTheMachine() {
        EmailOutbox row = new EmailOutbox();
        row.moveTo(EmailStatus.SENDING);
        row.moveTo(EmailStatus.SENT);
        assertThatThrownBy(() -> row.moveTo(EmailStatus.QUEUED)).isInstanceOf(ConflictException.class);
        assertThat(row.getStatus()).isEqualTo(EmailStatus.SENT);
    }
}
