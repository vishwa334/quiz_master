package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One try of one student at one quiz. Times are server times. The question snapshot, the question order and the option
 * order are fixed when the attempt starts. Marks fields are null until the attempt has been marked (counts stay null for
 * attempts migrated from the old results table). Move along the state machine only through {@link #moveTo}.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "quiz_attempt")
public class QuizAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "quiz_id", nullable = false, updatable = false)
    private Long quizId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    /** The organisation that owns the quiz (who may evaluate and publish). */
    @Column(name = "organisation_id", nullable = false, updatable = false)
    private Long organisationId;

    @Column(name = "attempt_no", nullable = false, updatable = false)
    private int attemptNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private AttemptStatus status = AttemptStatus.IN_PROGRESS;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "deadline_at", nullable = false, updatable = false)
    private Instant deadlineAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "submit_reason")
    private SubmitReason submitReason;

    @Column(name = "evaluated_at")
    private Instant evaluatedAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "published_by")
    private Long publishedBy;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "question_order", nullable = false, columnDefinition = "jsonb")
    private List<Long> questionOrder = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "option_order", nullable = false, columnDefinition = "jsonb")
    private Map<String, List<Long>> optionOrder = new HashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "question_snapshot", nullable = false, columnDefinition = "jsonb")
    private ExamSnapshot snapshot;

    @Column(name = "score")
    private BigDecimal score;

    @Column(name = "max_score")
    private BigDecimal maxScore;

    @Column(name = "correct_count")
    private Integer correctCount;

    @Column(name = "incorrect_count")
    private Integer incorrectCount;

    @Column(name = "attempted_count")
    private Integer attemptedCount;

    @Column(name = "unattempted_count")
    private Integer unattemptedCount;

    @Column(name = "pending_count")
    private Integer pendingCount;

    @Column(name = "time_taken_seconds")
    private Integer timeTakenSeconds;

    /** True/false once marked and the quiz has pass marks; null otherwise. */
    @Column(name = "passed")
    private Boolean passed;

    /** Every integrity event received (rows kept: the first 500; later ones are only counted). */
    @Column(name = "event_count", nullable = false)
    private int eventCount;

    /** Of those, the ones that count as warning signs (tab switches, full-screen exits, blocked copy ...). */
    @Column(name = "integrity_count", nullable = false)
    private int integrityCount;

    /** Assigned when the attempt is PUBLISHED (QM-XXXX-XXXX); the public verification page looks results up by it. */
    @Column(name = "verification_code")
    private String verificationCode;

    /** Frozen at publish: the grade letter of the scale in force then (null when the quiz has no marks). */
    @Column(name = "grade")
    private String grade;

    /** Frozen at publish: score / max score in percent, 2 decimals. */
    @Column(name = "percentage")
    private BigDecimal percentage;

    @Column(name = "legacy_result_id")
    private Long legacyResultId;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    /** Moves along the state machine (an illegal move is a 409). */
    public void moveTo(AttemptStatus next) {
        status.requireMoveTo(next);
        status = next;
    }

    public boolean running() {
        return status == AttemptStatus.IN_PROGRESS;
    }
}
