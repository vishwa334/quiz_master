package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** A student's saved answer to one question of an attempt (one row per attempt and question) with its marks. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "attempt_answer")
public class AttemptAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attempt_id", nullable = false, updatable = false)
    private Long attemptId;

    @Column(name = "question_id", nullable = false, updatable = false)
    private Long questionId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "selected_option_ids", nullable = false, columnDefinition = "jsonb")
    private List<Long> selectedOptionIds = new ArrayList<>();

    @Column(name = "text_answer")
    private String textAnswer;

    @Column(name = "marked_for_review", nullable = false)
    private boolean markedForReview;

    @Column(name = "visited", nullable = false)
    private boolean visited;

    @Column(name = "answered_at")
    private Instant answeredAt;

    /** Marks given by the engine (null for a written answer, which only an evaluator marks). */
    @Column(name = "auto_marks")
    private BigDecimal autoMarks;

    /** Marks given by an evaluator to a written answer (0 to the question's marks). */
    @Column(name = "awarded_marks")
    private BigDecimal awardedMarks;

    @Column(name = "evaluator_comment")
    private String evaluatorComment;

    @Column(name = "evaluated_by")
    private Long evaluatedBy;

    @Column(name = "evaluated_at")
    private Instant evaluatedAt;

    @Column(name = "is_correct")
    private Boolean correct;

    /** True when the student gave no answer (no option and no text, or only spaces). */
    public boolean blank() {
        return (selectedOptionIds == null || selectedOptionIds.isEmpty()) && (textAnswer == null || textAnswer.isBlank());
    }
}
