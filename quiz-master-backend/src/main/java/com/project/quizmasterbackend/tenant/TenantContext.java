package com.project.quizmasterbackend.tenant;

import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationStatus;

import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Who the caller is and which organisation they act in, for one request. Built from the token's "org" claim and the
 * database: roles and department ids only count when the organisation is ACTIVE and the membership is ACTIVE.
 * Otherwise the organisation id is null and there are no ORG_* authorities.
 */
public final class TenantContext {

    private final long userId;
    private final Long organisationId;
    private final Set<MembershipRole> roles;
    private final Set<Long> teacherDepartmentIds;
    private final Set<Long> studentDepartmentIds;

    private TenantContext(long userId, Long organisationId, Set<MembershipRole> roles,
                          Set<Long> teacherDepartmentIds, Set<Long> studentDepartmentIds) {
        this.userId = userId;
        this.organisationId = organisationId;
        this.roles = roles;
        this.teacherDepartmentIds = teacherDepartmentIds;
        this.studentDepartmentIds = studentDepartmentIds;
    }

    /** Context of a caller with no active organisation. */
    public static TenantContext withoutOrganisation(long userId) {
        return new TenantContext(userId, null, Set.of(), Set.of(), Set.of());
    }

    /**
     * @param organisation the organisation named by the token (null if none)
     * @param memberships  the user's memberships in that organisation, any status (departments already loaded)
     */
    public static TenantContext of(long userId, Organisation organisation, Collection<Membership> memberships) {
        if (organisation == null || organisation.getStatus() != OrganisationStatus.ACTIVE || memberships == null) {
            return withoutOrganisation(userId);
        }
        Set<MembershipRole> roles = EnumSet.noneOf(MembershipRole.class);
        Set<Long> teacherDepts = new HashSet<>();
        Set<Long> studentDepts = new HashSet<>();
        for (Membership m : memberships) {
            if (m.getStatus() != MembershipStatus.ACTIVE) continue;
            roles.add(m.getRole());
            Set<Long> ids = m.getDepartments().stream().map(Department::getId).collect(Collectors.toSet());
            if (m.getRole() == MembershipRole.TEACHER) teacherDepts.addAll(ids);
            if (m.getRole() == MembershipRole.STUDENT) studentDepts.addAll(ids);
        }
        if (roles.isEmpty()) return withoutOrganisation(userId);
        return new TenantContext(userId, organisation.getId(), roles, teacherDepts, studentDepts);
    }

    public long userId() {
        return userId;
    }

    /** The active organisation, or null. */
    public Long organisationId() {
        return organisationId;
    }

    public Set<MembershipRole> roles() {
        return roles;
    }

    public boolean has(MembershipRole role) {
        return roles.contains(role);
    }

    /** Departments of the caller's ACTIVE TEACHER membership. */
    public Set<Long> teacherDepartmentIds() {
        return teacherDepartmentIds;
    }

    /** Departments of the caller's ACTIVE STUDENT membership. */
    public Set<Long> studentDepartmentIds() {
        return studentDepartmentIds;
    }

    /** Departments the caller belongs to as teacher or student. */
    public Set<Long> ownDepartmentIds() {
        Set<Long> all = new HashSet<>(teacherDepartmentIds);
        all.addAll(studentDepartmentIds);
        return all;
    }

    /** "ORG_COLLEGE_ADMIN", "ORG_TEACHER", ... for the active organisation. */
    public Set<String> authorities() {
        return roles.stream().map(MembershipRole::authority).collect(Collectors.toSet());
    }
}
