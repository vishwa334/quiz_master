package com.project.quizmasterbackend.dto;

import java.util.List;

/** What POST assignments did: the new assignments, and how many targets were already assigned (left as they were). */
public record QuizAssignmentResult(List<QuizAssignmentView> created, int alreadyAssigned) {
}
