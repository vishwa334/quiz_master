package com.project.quizmasterbackend.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.hibernate.annotations.Formula;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Getter
@Setter
@ToString
@Table(name = "quizzes")
public class Quiz {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long quizId;

    @NotBlank
    @Size(max = 255)
    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "description", length = 5000)
    private String description;

    /** Published flag. JSON name stays "isActive", which is what the React app sends and reads. */
    @JsonProperty("isActive")
    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** Always the real number of questions (was a counter that drifted on delete). */
    @Formula("(select count(*) from questions q where q.quiz_quiz_id = quiz_id)")
    private int numOfQuestions;

    @ManyToOne(fetch = FetchType.EAGER)
    private Category category;

    @OneToMany(mappedBy = "quiz", fetch = FetchType.EAGER, cascade = CascadeType.ALL)
    @JsonIgnore
    @ToString.Exclude
    private Set<Question> questions = new HashSet<>();

    // No cascade: a quiz with results cannot be deleted (409), so student history is never lost.
    @OneToMany(mappedBy = "quiz", fetch = FetchType.LAZY)
    @JsonIgnore
    @ToString.Exclude
    private List<QuizResult> quizResults = new ArrayList<>();
}