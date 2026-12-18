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

    /** Sitemap: [id, slug, profile updatedAt] of ACTIVE creators below the cursor, highest id first. */
    @org.springframework.data.jpa.repository.Query("select o.id, o.slug, p.updatedAt from Organisation o join CreatorProfile p on p.organisationId = o.id "
            + "where o.type = com.project.quizmasterbackend.models.OrganisationType.INDIVIDUAL "
            + "and o.status = com.project.quizmasterbackend.models.OrganisationStatus.ACTIVE and o.id < :cursor order by o.id desc")
    java.util.List<Object[]> sitemapCreators(@org.springframework.data.repository.query.Param("cursor") long cursor,
                                              org.springframework.data.domain.Pageable page);
}
