package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A public link a creator used to have. It redirects to the creator's current link and is never reused by another creator. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "creator_slug_history")
public class CreatorSlugHistory {
    @Id
    @Column(name = "old_slug")
    private String oldSlug;

    @Column(name = "organisation_id", nullable = false)
    private Long organisationId;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt = Instant.now();
}
