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

/**
 * A subject (top level) or a subcategory (one level below). The JSON of the legacy /api/category endpoints stays
 * catId, title, description: the tree columns are never serialised there (see CategoryNodeView for the tree).
 */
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

    /** Null for a top-level subject. */
    @JsonIgnore
    @Column(name = "parent_id")
    private Long parentId;

    /** Unique among siblings. */
    @JsonIgnore
    @Column(name = "slug", nullable = false)
    private String slug;

    @JsonIgnore
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private CategoryStatus status = CategoryStatus.ACTIVE;

    @JsonIgnore
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    // No cascade: deleting a category that still has quizzes is refused (409) instead of wiping quizzes and results.
    @OneToMany(mappedBy = "category")
    @JsonIgnore
    @ToString.Exclude
    private List<Quiz> quizzes = new ArrayList<>();
}
