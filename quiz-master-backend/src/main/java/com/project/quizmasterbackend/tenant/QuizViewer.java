package com.project.quizmasterbackend.tenant;

import com.project.quizmasterbackend.models.MembershipRole;

import java.util.Set;

/**
 * Who is looking at a quiz: the user, whether they are the platform admin, the organisation of their token with their
 * roles in it, and the departments of their student membership. A null viewer is an anonymous visitor.
 */
public record QuizViewer(long userId, boolean platformAdmin, Long organisationId, Set<MembershipRole> roles, Set<Long> studentDepartmentIds) {

    public boolean has(MembershipRole role) {
        return roles.contains(role);
    }

    /** College admin, teacher or creator of the given organisation (whose token this is). */
    public boolean isStaffOf(long organisation) {
        return organisationId != null && organisationId == organisation
                && (has(MembershipRole.COLLEGE_ADMIN) || has(MembershipRole.TEACHER) || has(MembershipRole.CREATOR));
    }

    public boolean isStudentOf(long organisation) {
        return organisationId != null && organisationId == organisation && has(MembershipRole.STUDENT);
    }
}
