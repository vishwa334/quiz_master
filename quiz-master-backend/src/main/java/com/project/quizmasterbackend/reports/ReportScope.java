package com.project.quizmasterbackend.reports;

import java.util.Set;

/**
 * What the caller may read in dashboards and reports, worked out on the server from the token and the database (never from a request
 * parameter): the platform admin everything; a college admin their college; a teacher the students of their departments in their college;
 * a creator their own workspace; anyone else (a student, or a person with no college) only their own data.
 *
 * @param organisationId the college or creator workspace of the token (null for ADMIN and for a person with no active organisation)
 * @param departmentIds  the departments of an ACTIVE teacher membership (empty for the other kinds)
 */
public record ReportScope(Kind kind, long userId, Long organisationId, Set<Long> departmentIds) {

    public enum Kind {
        ADMIN, COLLEGE_ADMIN, TEACHER, CREATOR, STUDENT
    }

    public ReportScope {
        departmentIds = departmentIds == null ? Set.of() : Set.copyOf(departmentIds);
    }

    public boolean is(Kind k) {
        return kind == k;
    }

    /** True for the kinds that are tied to one organisation. */
    public boolean organisationBound() {
        return kind == Kind.COLLEGE_ADMIN || kind == Kind.TEACHER || kind == Kind.CREATOR;
    }
}
