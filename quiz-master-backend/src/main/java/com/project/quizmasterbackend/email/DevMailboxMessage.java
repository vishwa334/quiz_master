package com.project.quizmasterbackend.email;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** An email the DEV provider "sent": kept for the admin viewer, never delivered. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "dev_mailbox")
public class DevMailboxMessage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "outbox_id")
    private Long outboxId;

    @Column(name = "to_address", nullable = false)
    private String toAddress;

    @Column(name = "to_name")
    private String toName;

    @Column(name = "from_address", nullable = false)
    private String fromAddress;

    @Column(nullable = false)
    private String subject;

    @Column(name = "body_text", nullable = false)
    private String bodyText;

    @Column(name = "body_html", nullable = false)
    private String bodyHtml;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
