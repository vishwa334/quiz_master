package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A question in an organisation's bank. Quizzes reuse it through quiz_question. Choices live in question_option, accepted
 * short answers in question_accepted_answer. The old option1-4/answer columns still exist in the table but are no longer mapped.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "questions")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long quesId;

    @Column(name = "question", length = 5000, nullable = false)
    private String content;

    /** Legacy free-text image column (unused by the new code). */
    @Column(name = "image")
    private String image;

    @Column(name = "owner_organisation_id", nullable = false, updatable = false)
    private Long ownerOrganisationId;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private QuestionType type = QuestionType.SINGLE_CHOICE;

    @Column(name = "marks", nullable = false)
    private BigDecimal marks = BigDecimal.valueOf(5);

    @Column(name = "negative_marks", nullable = false)
    private BigDecimal negativeMarks = BigDecimal.ZERO;

    @Column(name = "explanation", length = 2000)
    private String explanation;

    @Column(name = "image_key")
    private String imageKey;

    @Column(name = "category_id")
    private Long categoryId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private QuestionStatus status = QuestionStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @OneToMany(mappedBy = "question", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    @org.hibernate.annotations.BatchSize(size = 100)
    private List<QuestionOption> options = new ArrayList<>();

    @OneToMany(mappedBy = "question", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    @org.hibernate.annotations.BatchSize(size = 100)
    private List<QuestionAcceptedAnswer> acceptedAnswers = new ArrayList<>();

    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }
}
