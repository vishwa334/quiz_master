package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A quiz owned by one organisation (the platform, a college or a creator workspace). Its questions come from the
 * question bank through quiz_question. is_active is the legacy flag and always equals (status = PUBLISHED).
 */
@Entity
@Getter
@Setter
@ToString
@NoArgsConstructor
@Table(name = "quizzes")
public class Quiz {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long quizId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "description", length = 5000)
    private String description;

    /** Legacy published flag, kept in step with status by syncLegacyFlag(). */
    @Column(name = "is_active", nullable = false)
    private boolean active;

    @ManyToOne(fetch = FetchType.EAGER)
    private Category category;

    @Column(name = "owner_organisation_id", nullable = false, updatable = false)
    private Long ownerOrganisationId;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "slug", nullable = false)
    private String slug;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private QuizStatus status = QuizStatus.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false)
    private QuizVisibility visibility = QuizVisibility.PRIVATE;

    @Enumerated(EnumType.STRING)
    @Column(name = "difficulty", nullable = false)
    private Difficulty difficulty = Difficulty.MEDIUM;

    @Column(name = "instructions", length = 5000)
    private String instructions;

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    @Column(name = "starts_at")
    private Instant startsAt;

    @Column(name = "ends_at")
    private Instant endsAt;

    /** Null = unlimited. */
    @Column(name = "max_attempts")
    private Integer maxAttempts;

    @Column(name = "pass_marks")
    private BigDecimal passMarks;

    @Column(name = "negative_marking", nullable = false)
    private boolean negativeMarking;

    @Column(name = "shuffle_questions", nullable = false)
    private boolean shuffleQuestions;

    @Column(name = "shuffle_options", nullable = false)
    private boolean shuffleOptions;

    /** true: results of this quiz wait until its staff publish them (otherwise objective-only results show at once). */
    @Column(name = "hold_results", nullable = false)
    private boolean holdResults;

    /** false: results of this quiz show marks, percentage and pass/fail but no grade letter. */
    @Column(name = "show_grades", nullable = false)
    private boolean showGrades = true;

    /** What a student may review once the result is published. */
    @Enumerated(EnumType.STRING)
    @Column(name = "review_mode", nullable = false)
    private ReviewMode reviewMode = ReviewMode.FULL;

    @Column(name = "price_paise", nullable = false)
    private long pricePaise;

    @Column(name = "currency", nullable = false)
    private String currency = "INR";

    @Column(name = "published_at")
    private Instant publishedAt;

    /** The {slug} of /quiz/{slug}; unique platform-wide. Set once the quiz is PUBLIC and PUBLISHED and kept afterwards. */
    @Column(name = "public_slug")
    private String publicSlug;

    /** When the owner last changed the public link; null = never (the first change is allowed at once, then one per 30 days). */
    @Column(name = "public_slug_changed_at")
    private Instant publicSlugChangedAt;

    /** Position among the admin's featured quizzes (1 = first); null = not featured. Only PUBLIC and PUBLISHED quizzes. */
    @Column(name = "featured_rank")
    private Integer featuredRank;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @PrePersist
    @PreUpdate
    void syncLegacyFlag() {
        this.active = status == QuizStatus.PUBLISHED;
        this.updatedAt = Instant.now();
    }

    /** Moves along the state machine (illegal moves are 409) and keeps published_at and the legacy flag right. */
    public void moveTo(QuizStatus next) {
        if (next == status) return;
        status.requireMoveTo(next);
        if (next == QuizStatus.PUBLISHED && publishedAt == null) publishedAt = Instant.now();
        status = next;
        syncLegacyFlag();
    }
}
