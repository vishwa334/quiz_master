package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** The public profile of an individual creator; one row per INDIVIDUAL organisation (same id). */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "creator_profile")
public class CreatorProfile {
    @Id
    @Column(name = "organisation_id")
    private Long organisationId;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    private String bio;

    /** Storage key of an image in the creator's own media; null = no photo. */
    @Column(name = "photo_key")
    private String photoKey;

    private String qualifications;

    /** JSON array of tags. */
    @Column(columnDefinition = "text")
    private String subjects;

    @Column(name = "website_url")
    private String websiteUrl;

    @Column(name = "youtube_url")
    private String youtubeUrl;

    @Column(name = "linkedin_url")
    private String linkedinUrl;

    @Column(name = "slug_changed_at")
    private Instant slugChangedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
