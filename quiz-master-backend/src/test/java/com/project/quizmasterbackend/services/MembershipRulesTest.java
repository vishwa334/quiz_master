package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.models.User;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MembershipRulesTest {

    private static Membership membership(long userId, MembershipRole role, MembershipStatus status) {
        User u = new User();
        u.setUserId(userId);
        Membership m = new Membership();
        m.setUser(u);
        m.setRole(role);
        m.setStatus(status);
        return m;
    }

    @Test
    void lastActiveCollegeAdminCannotBeSuspendedEvenByAnotherPerson() {
        Membership last = membership(1, MembershipRole.COLLEGE_ADMIN, MembershipStatus.ACTIVE);
        assertThatThrownBy(() -> MembershipRules.requireAllowed(last, MembershipStatus.SUSPENDED, 99, 1))
                .isInstanceOf(ConflictException.class).hasMessageContaining("last active college admin");
    }

    @Test
    void collegeAdminCannotSuspendOrRejectSelf() {
        Membership self = membership(5, MembershipRole.COLLEGE_ADMIN, MembershipStatus.ACTIVE);
        assertThatThrownBy(() -> MembershipRules.requireAllowed(self, MembershipStatus.SUSPENDED, 5, 3))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> MembershipRules.requireAllowed(self, MembershipStatus.REJECTED, 5, 3))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void otherAdminOrOtherRoleCanBeSuspended() {
        Membership otherAdmin = membership(6, MembershipRole.COLLEGE_ADMIN, MembershipStatus.ACTIVE);
        assertThatCode(() -> MembershipRules.requireAllowed(otherAdmin, MembershipStatus.SUSPENDED, 5, 2)).doesNotThrowAnyException();
        Membership student = membership(7, MembershipRole.STUDENT, MembershipStatus.ACTIVE);
        assertThatCode(() -> MembershipRules.requireAllowed(student, MembershipStatus.SUSPENDED, 5, 1)).doesNotThrowAnyException();
    }

    @Test
    void lastActiveAdminAndSelfCannotBeRemoved() {
        Membership last = membership(1, MembershipRole.COLLEGE_ADMIN, MembershipStatus.ACTIVE);
        assertThatThrownBy(() -> MembershipRules.requireAllowed(last, MembershipStatus.REMOVED, 99, 1))
                .isInstanceOf(ConflictException.class).hasMessageContaining("last active college admin")
                .extracting(e -> ((ConflictException) e).reason()).isEqualTo("LAST_ADMIN");
        Membership self = membership(5, MembershipRole.TEACHER, MembershipStatus.ACTIVE);
        assertThatThrownBy(() -> MembershipRules.requireAllowed(self, MembershipStatus.REMOVED, 5, 3))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((ConflictException) e).reason()).isEqualTo("SELF_ACTION");
    }

    @Test
    void otherMembersAndNonActiveAdminsCanBeRemoved() {
        Membership student = membership(7, MembershipRole.STUDENT, MembershipStatus.SUSPENDED);
        assertThatCode(() -> MembershipRules.requireAllowed(student, MembershipStatus.REMOVED, 5, 1)).doesNotThrowAnyException();
        Membership suspendedAdmin = membership(8, MembershipRole.COLLEGE_ADMIN, MembershipStatus.SUSPENDED);
        assertThatCode(() -> MembershipRules.requireAllowed(suspendedAdmin, MembershipStatus.REMOVED, 5, 1)).doesNotThrowAnyException();
    }

    @Test
    void removedCanOnlyComeBackThroughReAdd() {
        assertThatCode(MembershipStatus.REMOVED::requireReAdd).doesNotThrowAnyException();
        for (MembershipStatus s : MembershipStatus.values()) {
            if (s != MembershipStatus.REMOVED) {
                assertThatThrownBy(s::requireReAdd).isInstanceOf(ConflictException.class);
            }
        }
    }

    @Test
    void approvalsAndReactivationAreNotGuarded() {
        Membership self = membership(5, MembershipRole.COLLEGE_ADMIN, MembershipStatus.SUSPENDED);
        assertThatCode(() -> MembershipRules.requireAllowed(self, MembershipStatus.ACTIVE, 5, 0)).doesNotThrowAnyException();
    }
}
