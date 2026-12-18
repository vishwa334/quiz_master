package com.project.quizmasterbackend.dto;

import java.time.Instant;

/**
 * One assignment of a quiz. targetType is DEPARTMENT or STUDENT; studentCount is the department's active students
 * (1 for a single student).
 */
public record QuizAssignmentView(Long id, long quizId, String targetType, Long departmentId, String departmentName,
                                 Long userId, String userName, Long assignedBy, String assignedByName, Instant assignedAt,
                                 int studentCount) {
}
