package com.project.quizmasterbackend.tenant;

import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationStatus;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TenantContextTest {

    private static Organisation org(long id, OrganisationStatus status) {
        Organisation o = new Organisation();
        o.setId(id);
        o.setStatus(status);
        return o;
    }

    private static Department dept(long id) {
        Department d = new Department();
        d.setId(id);
        return d;
    }

    private static Membership membership(MembershipRole role, MembershipStatus status, Department... depts) {
        Membership m = new Membership();
        m.setRole(role);
        m.setStatus(status);
        m.getDepartments().addAll(List.of(depts));
        return m;
    }

    @Test
    void activeMembershipInActiveOrganisationGivesOrgAuthority() {
        TenantContext ctx = TenantContext.of(7, org(3, OrganisationStatus.ACTIVE),
                List.of(membership(MembershipRole.COLLEGE_ADMIN, MembershipStatus.ACTIVE)));
        assertThat(ctx.organisationId()).isEqualTo(3L);
        assertThat(ctx.authorities()).containsExactly("ORG_COLLEGE_ADMIN");
        assertThat(ctx.userId()).isEqualTo(7);
    }

    @Test
    void inactiveOrganisationGivesNoOrgAuthority() {
        for (OrganisationStatus s : List.of(OrganisationStatus.APPLIED, OrganisationStatus.REJECTED, OrganisationStatus.SUSPENDED)) {
            TenantContext ctx = TenantContext.of(7, org(3, s), List.of(membership(MembershipRole.TEACHER, MembershipStatus.ACTIVE)));
            assertThat(ctx.authorities()).as("org %s", s).isEmpty();
            assertThat(ctx.organisationId()).isNull();
        }
    }

    @Test
    void inactiveMembershipGivesNoOrgAuthority() {
        for (MembershipStatus s : List.of(MembershipStatus.PENDING, MembershipStatus.REJECTED, MembershipStatus.SUSPENDED)) {
            TenantContext ctx = TenantContext.of(7, org(3, OrganisationStatus.ACTIVE), List.of(membership(MembershipRole.STUDENT, s)));
            assertThat(ctx.authorities()).as("membership %s", s).isEmpty();
            assertThat(ctx.organisationId()).isNull();
        }
    }

    @Test
    void noOrganisationOrNoMembershipsGivesNothing() {
        assertThat(TenantContext.of(7, null, List.of()).authorities()).isEmpty();
        assertThat(TenantContext.of(7, org(3, OrganisationStatus.ACTIVE), List.of()).authorities()).isEmpty();
        assertThat(TenantContext.withoutOrganisation(7).organisationId()).isNull();
    }

    @Test
    void severalActiveRolesAndTheirDepartmentsAreCollected() {
        TenantContext ctx = TenantContext.of(7, org(3, OrganisationStatus.ACTIVE), List.of(
                membership(MembershipRole.TEACHER, MembershipStatus.ACTIVE, dept(10), dept(11)),
                membership(MembershipRole.STUDENT, MembershipStatus.ACTIVE, dept(20)),
                membership(MembershipRole.COLLEGE_ADMIN, MembershipStatus.SUSPENDED)));
        assertThat(ctx.authorities()).containsExactlyInAnyOrder("ORG_TEACHER", "ORG_STUDENT");
        assertThat(ctx.teacherDepartmentIds()).containsExactlyInAnyOrder(10L, 11L);
        assertThat(ctx.ownDepartmentIds()).containsExactlyInAnyOrder(10L, 11L, 20L);
    }
}
