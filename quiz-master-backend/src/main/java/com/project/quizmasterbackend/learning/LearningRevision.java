package com.project.quizmasterbackend.learning;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A pending edit (and optionally a replacement PDF) of a PUBLISHED public item, waiting for the admin. The live version stays as it is. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "learning_item_revision")
public class LearningRevision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "item_id", nullable = false, updatable = false)
    private Long itemId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RevisionStatus status = RevisionStatus.PENDING;

    @Column(nullable = false)
    private String title;

    private String summary;

    @Column(name = "body_html")
    private String bodyHtml;

    @Column(name = "video_url")
    private String videoUrl;

    @Column(name = "reading_minutes")
    private Integer readingMinutes;

    @Column(name = "file_storage_key")
    private String fileStorageKey;

    @Column(name = "file_original_name")
    private String fileOriginalName;

    @Column(name = "file_size_bytes")
    private Long fileSizeBytes;

    @Column(name = "file_page_count")
    private Integer filePageCount;

    @Column(name = "file_thumbnail_media_id")
    private Long fileThumbnailMediaId;

    @Column(name = "file_sha256")
    private String fileSha256;

    /** A replacement cover image waiting for the same review (null = the cover is not being changed). */
    @Column(name = "cover_media_id")
    private Long coverMediaId;

    /** The edit removes the live cover (no replacement). Never set together with coverMediaId. */
    @Column(name = "remove_cover", nullable = false)
    private boolean removeCover;

    @Column(name = "submitted_by", nullable = false, updatable = false)
    private Long submittedBy;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "review_note")
    private String reviewNote;

    public boolean hasFile() {
        return fileStorageKey != null;
    }
}
