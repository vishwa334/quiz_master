package com.project.quizmasterbackend.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** The grade scale of one organisation, or (organisationId null) the platform default every other organisation falls back to. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "grade_scale")
public class GradeScale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organisation_id", updatable = false)
    private Long organisationId;

    /** Sorted from the highest minimum percentage down; the last band starts at 0. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "bands", nullable = false, columnDefinition = "jsonb")
    private List<GradeBand> bands = new ArrayList<>();

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
