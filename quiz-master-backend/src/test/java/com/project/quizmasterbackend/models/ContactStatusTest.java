package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The contact message workflow: NEW to READ or ARCHIVED, READ back to NEW or on to ARCHIVED, ARCHIVED only restored to READ. */
class ContactStatusTest {

    @Test
    void everyMoveIsDefinedAndNothingElseIsAllowed() {
        assertThat(ContactStatus.NEW.allowedNext()).containsExactlyInAnyOrder(ContactStatus.READ, ContactStatus.ARCHIVED);
        assertThat(ContactStatus.READ.allowedNext()).containsExactlyInAnyOrder(ContactStatus.NEW, ContactStatus.ARCHIVED);
        assertThat(ContactStatus.ARCHIVED.allowedNext()).containsExactly(ContactStatus.READ);
        for (ContactStatus s : ContactStatus.values()) assertThat(s.canMoveTo(s)).as("%s to itself", s).isFalse();
    }

    @Test
    void anIllegalMoveIsAConflict() {
        assertThatThrownBy(() -> ContactStatus.ARCHIVED.requireMoveTo(ContactStatus.NEW)).isInstanceOf(ConflictException.class);
        ContactStatus.NEW.requireMoveTo(ContactStatus.READ);
    }
}
