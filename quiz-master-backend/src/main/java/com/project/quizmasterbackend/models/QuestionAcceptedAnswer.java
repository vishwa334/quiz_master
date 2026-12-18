package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One accepted answer of a SHORT_ANSWER question. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "question_accepted_answer")
public class QuestionAcceptedAnswer {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    @Column(name = "answer", nullable = false)
    private String answer;

    @Column(name = "case_sensitive", nullable = false)
    private boolean caseSensitive;

    public QuestionAcceptedAnswer(Question question, String answer, boolean caseSensitive) {
        this.question = question;
        this.answer = answer;
        this.caseSensitive = caseSensitive;
    }
}
