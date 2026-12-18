package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.DepartmentStatus;

import java.time.Instant;

/** joinCode is only filled for college admins (teachers and students never see it). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DepartmentView(Long id, String name, DepartmentStatus status, String joinCode, Instant createdAt) {

    public static DepartmentView from(Department d, boolean withJoinCode) {
        return new DepartmentView(d.getId(), d.getName(), d.getStatus(), withJoinCode ? d.getJoinCode() : null, d.getCreatedAt());
    }
}
