package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A public link a quiz used to have. It redirects to the quiz's current link and is never reused by another quiz. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "quiz_slug_history")
public class QuizSlugHistory {
    @Id
    @Column(name = "old_slug")
    private String oldSlug;

    @Column(name = "quiz_id", nullable = false)
    private Long quizId;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt = Instant.now();
}
