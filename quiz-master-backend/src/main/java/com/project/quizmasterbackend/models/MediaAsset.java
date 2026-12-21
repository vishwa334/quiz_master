package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** An uploaded image in the media library. The bytes live in the StorageService under storageKey. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "media_asset")
public class MediaAsset {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "storage_key", nullable = false, unique = true)
    private String storageKey;

    @Column(name = "original_name")
    private String originalName;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    private Integer width;

    private Integer height;

    /** Owner workspace: null = the platform admin's library, set = uploaded by that creator. */
    @Column(name = "organisation_id")
    private Long organisationId;

    @Column(name = "uploaded_by")
    private Long uploadedBy;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();

    /** LIBRARY images show in the media libraries; profile photos and college logos do not. */
    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false)
    private MediaPurpose purpose = MediaPurpose.LIBRARY;
}
