package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** One editable section of a public page: the working draft and the published copy the public site shows. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "site_content")
public class SiteContent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String page;

    @Column(nullable = false)
    private String section;

    @Column(name = "draft_json", nullable = false)
    private String draftJson;

    @Column(name = "published_json")
    private String publishedJson;

    @Column(name = "published_version", nullable = false)
    private int publishedVersion;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "published_by")
    private Long publishedBy;
}
