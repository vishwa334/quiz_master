package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.GradeScale;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface GradeScaleRepository extends JpaRepository<GradeScale, Long> {

    Optional<GradeScale> findByOrganisationId(Long organisationId);

    /** The platform default (the one row without an organisation). */
    @Query("select g from GradeScale g where g.organisationId is null")
    Optional<GradeScale> findDefault();

    @Query("select count(g) from GradeScale g where g.organisationId = :organisationId")
    long countOf(@Param("organisationId") Long organisationId);
}
