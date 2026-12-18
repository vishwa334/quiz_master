package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface OrganisationRepository extends JpaRepository<Organisation, Long>, JpaSpecificationExecutor<Organisation> {
    boolean existsBySlug(String slug);

    Optional<Organisation> findBySlug(String slug);

    Optional<Organisation> findBySlugAndType(String slug, OrganisationType type);

    Optional<Organisation> findFirstByType(OrganisationType type);
}
