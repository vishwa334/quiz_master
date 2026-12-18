package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.Organisation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface OrganisationRepository extends JpaRepository<Organisation, Long>, JpaSpecificationExecutor<Organisation> {
    boolean existsBySlug(String slug);
}
