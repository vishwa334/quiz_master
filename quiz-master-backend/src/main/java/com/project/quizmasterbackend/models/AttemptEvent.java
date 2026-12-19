package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** One thing the exam window reported (tab switch, full-screen exit, blocked copy ...), stamped with the server clock. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "attempt_event")
public class AttemptEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attempt_id", nullable = false, updatable = false)
    private Long attemptId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private AttemptEventType type;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "details")
    private String details;

    public AttemptEvent(Long attemptId, AttemptEventType type, Instant occurredAt, String details) {
        this.attemptId = attemptId;
        this.type = type;
        this.occurredAt = occurredAt;
        this.details = details;
    }
}
