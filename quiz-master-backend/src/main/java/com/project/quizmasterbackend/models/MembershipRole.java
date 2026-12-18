package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.FieldValidationException;

/** Role of a user inside one organisation. CREATOR is reserved for Phase 5. */
public enum MembershipRole {
    COLLEGE_ADMIN, TEACHER, STUDENT, CREATOR;

    /** Authority string put in the SecurityContext while this role is active in the token's organisation. */
    public String authority() {
        return "ORG_" + name();
    }

    /** Department-count rule: STUDENT exactly 1, TEACHER at least 1, COLLEGE_ADMIN (and CREATOR) none. */
    public boolean acceptsDepartmentCount(int count) {
        return switch (this) {
            case STUDENT -> count == 1;
            case TEACHER -> count >= 1;
            case COLLEGE_ADMIN, CREATOR -> count == 0;
        };
    }

    public void requireDepartmentCount(int count) {
        if (!acceptsDepartmentCount(count)) {
            String rule = switch (this) {
                case STUDENT -> "a student belongs to exactly one department";
                case TEACHER -> "a teacher needs at least one department";
                default -> "this role has no departments";
            };
            throw new FieldValidationException("departmentIds", rule);
        }
    }
}
