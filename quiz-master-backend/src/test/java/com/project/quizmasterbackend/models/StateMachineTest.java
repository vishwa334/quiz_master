package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StateMachineTest {

    private static final Map<MembershipStatus, Set<MembershipStatus>> MEMBERSHIP_LEGAL = Map.of(
            MembershipStatus.PENDING, Set.of(MembershipStatus.ACTIVE, MembershipStatus.REJECTED, MembershipStatus.REMOVED),
            MembershipStatus.ACTIVE, Set.of(MembershipStatus.SUSPENDED, MembershipStatus.REMOVED),
            MembershipStatus.SUSPENDED, Set.of(MembershipStatus.ACTIVE, MembershipStatus.REMOVED),
            MembershipStatus.REJECTED, Set.of(),
            MembershipStatus.REMOVED, Set.of());

    private static final Map<OrganisationStatus, Set<OrganisationStatus>> ORGANISATION_LEGAL = Map.of(
            OrganisationStatus.APPLIED, Set.of(OrganisationStatus.ACTIVE, OrganisationStatus.REJECTED),
            OrganisationStatus.ACTIVE, Set.of(OrganisationStatus.SUSPENDED),
            OrganisationStatus.SUSPENDED, Set.of(OrganisationStatus.ACTIVE),
            OrganisationStatus.REJECTED, Set.of());

    @Test
    void membershipEveryTransitionLegalOrIllegal() {
        for (MembershipStatus from : MembershipStatus.values()) {
            for (MembershipStatus to : MembershipStatus.values()) {
                boolean legal = MEMBERSHIP_LEGAL.get(from).contains(to);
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
    void organisationEveryTransitionLegalOrIllegal() {
        for (OrganisationStatus from : OrganisationStatus.values()) {
            for (OrganisationStatus to : OrganisationStatus.values()) {
                boolean legal = ORGANISATION_LEGAL.get(from).contains(to);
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
    void departmentCanOnlyBeArchived() {
        DepartmentStatus.ACTIVE.requireMoveTo(DepartmentStatus.ARCHIVED);
        assertThatThrownBy(() -> DepartmentStatus.ARCHIVED.requireMoveTo(DepartmentStatus.ACTIVE)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> DepartmentStatus.ARCHIVED.requireMoveTo(DepartmentStatus.ARCHIVED)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> DepartmentStatus.ACTIVE.requireMoveTo(DepartmentStatus.ACTIVE)).isInstanceOf(ConflictException.class);
    }

    @Test
    void departmentCountRulePerRole() {
        // STUDENT exactly 1
        assertThat(MembershipRole.STUDENT.acceptsDepartmentCount(0)).isFalse();
        assertThat(MembershipRole.STUDENT.acceptsDepartmentCount(1)).isTrue();
        assertThat(MembershipRole.STUDENT.acceptsDepartmentCount(2)).isFalse();
        // TEACHER at least 1
        assertThat(MembershipRole.TEACHER.acceptsDepartmentCount(0)).isFalse();
        assertThat(MembershipRole.TEACHER.acceptsDepartmentCount(1)).isTrue();
        assertThat(MembershipRole.TEACHER.acceptsDepartmentCount(5)).isTrue();
        // COLLEGE_ADMIN none
        assertThat(MembershipRole.COLLEGE_ADMIN.acceptsDepartmentCount(0)).isTrue();
        assertThat(MembershipRole.COLLEGE_ADMIN.acceptsDepartmentCount(1)).isFalse();
        assertThatThrownBy(() -> MembershipRole.STUDENT.requireDepartmentCount(2)).isInstanceOf(FieldValidationException.class);
        MembershipRole.TEACHER.requireDepartmentCount(3);
    }

    @Test
    void authorityNamesAreOrgPrefixed() {
        assertThat(MembershipRole.COLLEGE_ADMIN.authority()).isEqualTo("ORG_COLLEGE_ADMIN");
        assertThat(MembershipRole.TEACHER.authority()).isEqualTo("ORG_TEACHER");
        assertThat(MembershipRole.STUDENT.authority()).isEqualTo("ORG_STUDENT");
    }
}
