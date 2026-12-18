package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A college quiz given to one department or one student (exactly one of departmentId / userId is set). */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "quiz_assignment")
public class QuizAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "quiz_id", nullable = false, updatable = false)
    private Long quizId;

    @Column(name = "organisation_id", nullable = false, updatable = false)
    private Long organisationId;

    @Column(name = "department_id", updatable = false)
    private Long departmentId;

    @Column(name = "user_id", updatable = false)
    private Long userId;

    @Column(name = "assigned_by", updatable = false)
    private Long assignedBy;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt = Instant.now();

    public static QuizAssignment toDepartment(long quizId, long organisationId, long departmentId, Long assignedBy) {
        QuizAssignment a = new QuizAssignment();
        a.quizId = quizId;
        a.organisationId = organisationId;
        a.departmentId = departmentId;
        a.assignedBy = assignedBy;
        return a;
    }

    public static QuizAssignment toStudent(long quizId, long organisationId, long userId, Long assignedBy) {
        QuizAssignment a = new QuizAssignment();
        a.quizId = quizId;
        a.organisationId = organisationId;
        a.userId = userId;
        a.assignedBy = assignedBy;
        return a;
    }
}
