package com.project.quizmasterbackend.models;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Entity
@Getter
@Setter
@ToString
@Table(name = "questions")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long quesId;

    @NotBlank
    @Size(max = 5000)
    @Column(name = "question", length = 5000, nullable = false)
    private String content;

    @Column(name = "image")
    private String image;

    @Column(name = "option1")
    private String option1;

    @Column(name = "option2")
    private String option2;

    @Column(name = "option3")
    private String option3;

    @Column(name = "option4")
    private String option4;

    @NotBlank
    @Pattern(regexp = "option[1-4]", message = "answer must be option1, option2, option3 or option4")
    @Column(name = "answer", nullable = false)
    private String answer;

    @ManyToOne(fetch = FetchType.EAGER)
    private Quiz quiz;
}

