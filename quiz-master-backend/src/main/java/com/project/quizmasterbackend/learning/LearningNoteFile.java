package com.project.quizmasterbackend.learning;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** The PDF of a NOTE: where its bytes are stored, its size, page count, first-page thumbnail and checksum. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "learning_note_file")
public class LearningNoteFile {

    @Id
    @Column(name = "item_id")
    private Long itemId;

    @Column(name = "storage_key", nullable = false)
    private String storageKey;

    @Column(name = "original_name")
    private String originalName;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "page_count")
    private Integer pageCount;

    @Column(name = "thumbnail_media_id")
    private Long thumbnailMediaId;

    @Column(nullable = false)
    private String sha256;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();

    @Column(name = "replaced_count", nullable = false)
    private int replacedCount;
}
