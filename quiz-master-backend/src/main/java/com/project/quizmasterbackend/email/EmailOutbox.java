package com.project.quizmasterbackend.email;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** One email waiting to be sent, being sent, or done. Rendered subject and bodies are stored; they never hold passwords. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "email_outbox")
public class EmailOutbox {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organisation_id")
    private Long organisationId;

    @Column(nullable = false)
    private String template;

    @Column(name = "to_address", nullable = false)
    private String toAddress;

    @Column(name = "to_name")
    private String toName;

    @Column(nullable = false)
    private String subject;

    @Column(name = "body_text", nullable = false)
    private String bodyText;

    @Column(name = "body_html", nullable = false)
    private String bodyHtml;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EmailStatus status = EmailStatus.QUEUED;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt = Instant.now();

    /** When the dispatcher claimed it (set while SENDING; used for crash recovery). */
    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "provider_used")
    private String providerUsed;

    @Column(name = "provider_message_id")
    private String providerMessageId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "dedupe_key")
    private String dedupeKey;

    /** Moves to another state; illegal moves throw ConflictException (409). */
    public void moveTo(EmailStatus next) {
        status.requireMoveTo(next);
        status = next;
    }
}
