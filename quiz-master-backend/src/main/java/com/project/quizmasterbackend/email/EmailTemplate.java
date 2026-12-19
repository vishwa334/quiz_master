package com.project.quizmasterbackend.email;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** An admin's version of a built-in email template. No row for a key means the built-in file template is used. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "email_template")
public class EmailTemplate {
    @Id
    @Column(name = "template_key")
    private String key;

    @Column(nullable = false)
    private String subject;

    @Column(name = "html_body", nullable = false)
    private String htmlBody;

    @Column(name = "text_body", nullable = false)
    private String textBody;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(nullable = false)
    private int version = 1;
}
