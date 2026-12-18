package com.project.quizmasterbackend.dto;

import java.util.List;

/** Who to give a college quiz to: whole departments and/or single students (user ids). At most 200 targets per call. */
public record QuizAssignmentRequest(List<Long> departmentIds, List<Long> userIds) {
}
