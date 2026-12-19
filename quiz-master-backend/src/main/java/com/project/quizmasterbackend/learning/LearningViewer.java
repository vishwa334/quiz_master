package com.project.quizmasterbackend.learning;

import java.util.Set;

/**
 * Who is reading: the signed-in person's user id (null for a visitor who is not signed in), the college of their token with whether they
 * are its college admin, and the departments they belong to as teacher or student there. The platform admin reads like anyone
 * else when reading (public content only); they review through the admin screens and may open a note's file for a review.
 */
public record LearningViewer(Long userId, Long organisationId, boolean collegeAdmin, Set<Long> departmentIds, boolean platformAdmin) {

    public static final LearningViewer ANONYMOUS = new LearningViewer(null, null, false, Set.of(), false);

    public boolean signedIn() {
        return userId != null;
    }

    /** True when this person is a member of the college (any role) in the token. */
    public boolean memberOf(long organisation) {
        return organisationId != null && organisationId == organisation;
    }

    public boolean inAnyDepartment(Set<Long> departments) {
        for (Long d : departments) if (departmentIds.contains(d)) return true;
        return false;
    }
}
