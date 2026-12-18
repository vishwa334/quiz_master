package com.project.quizmasterbackend.models;

import lombok.*;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Getter
@Setter
@ToString
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "quiz_results")
public class QuizResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long quizResId;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "total_obtained_marks")
    private float totalObtainedMarks;

    @Column(name = "attempt_datetime")
    private String attemptDatetime;

    /** The real moment of the attempt (attempt_datetime is free text); null for old rows whose text could not be read. */
    @Column(name = "attempted_at")
    private Instant attemptedAt;

    @ManyToOne(fetch = FetchType.EAGER)
    private Quiz quiz;


}
