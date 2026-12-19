package com.project.quizmasterbackend.email;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A file the DEV provider "delivered" with an email (kept so developers and tests can open it). */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "dev_mailbox_attachment")
public class DevMailboxAttachment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "mailbox_id", nullable = false)
    private Long mailboxId;

    @Column(nullable = false)
    private String filename;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private int sizeBytes;

    @Basic(fetch = FetchType.LAZY)
    @Column(nullable = false)
    private byte[] content;
}
