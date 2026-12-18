package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record DepartmentIdsRequest(@NotNull List<Long> departmentIds) {
}
