package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** A bank question placed in a quiz: its order and an optional marks override for this quiz only. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "quiz_question")
public class QuizQuestion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "quiz_id", nullable = false)
    private Long quizId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "position", nullable = false)
    private int position;

    @Column(name = "marks_override")
    private BigDecimal marksOverride;

    public QuizQuestion(Long quizId, Long questionId, int position, BigDecimal marksOverride) {
        this.quizId = quizId;
        this.questionId = questionId;
        this.position = position;
        this.marksOverride = marksOverride;
    }
}
