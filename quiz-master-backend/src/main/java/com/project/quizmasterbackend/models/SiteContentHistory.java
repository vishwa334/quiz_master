package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A published version of a section, kept forever so it can be restored into the draft. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "site_content_history")
public class SiteContentHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "site_content_id", nullable = false)
    private Long siteContentId;

    @Column(nullable = false)
    private int version;

    @Column(name = "content_json", nullable = false)
    private String contentJson;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt = Instant.now();

    @Column(name = "published_by")
    private Long publishedBy;
}
