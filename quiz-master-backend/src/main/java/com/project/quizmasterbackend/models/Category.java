package com.project.quizmasterbackend.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
@ToString
@Table(name = "categories")
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long catId;

    @NotBlank
    @Size(max = 255)
    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "description")
    private String description;

    // No cascade: deleting a category that still has quizzes is refused (409) instead of wiping quizzes and results.
    @OneToMany(mappedBy = "category")
    @JsonIgnore
    @ToString.Exclude
    private List<Quiz> quizzes = new ArrayList<>();
}
