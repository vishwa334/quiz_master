package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** The temporary password of a newly created user, AES-GCM encrypted. Deleted by the one download or after 24 h. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "member_import_credential")
public class MemberImportCredential {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "import_id", nullable = false)
    private Long importId;

    @Column(name = "row_no", nullable = false)
    private int rowNo;

    @Column(nullable = false)
    private String username;

    @Column(nullable = false)
    private String email;

    @Column(name = "password_enc", nullable = false)
    private String passwordEnc;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
