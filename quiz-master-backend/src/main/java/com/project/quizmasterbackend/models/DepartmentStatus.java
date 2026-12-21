package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.exceptions.ConflictException;

import java.util.EnumSet;
import java.util.Set;

/** Department state machine: ACTIVE -> ARCHIVED (college admin). An archived department's join code stops working. */
public enum DepartmentStatus {
    ACTIVE, ARCHIVED;

    public Set<DepartmentStatus> allowedNext() {
        return this == ACTIVE ? EnumSet.of(ARCHIVED) : EnumSet.noneOf(DepartmentStatus.class);
    }

    public void requireMoveTo(DepartmentStatus next) {
        if (!allowedNext().contains(next)) {
            throw new ConflictException("Department cannot move from " + this + " to " + next);
        }
    }
}
