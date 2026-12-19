package com.project.quizmasterbackend.email;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Which PDF a queued email carries. Only the reference is stored; {@link AttachmentRenderer} builds the bytes when the email is sent. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "email_attachment")
public class EmailAttachment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "outbox_id", nullable = false)
    private Long outboxId;

    @Column(nullable = false)
    private String filename;

    @Column(name = "content_type", nullable = false)
    private String contentType = "application/pdf";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EmailAttachmentKind kind;

    @Column(name = "ref_id", nullable = false)
    private Long refId;

    public EmailAttachmentRef ref() {
        return new EmailAttachmentRef(kind, refId, filename);
    }
}
