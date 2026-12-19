package com.project.quizmasterbackend.learning;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LearningItemRepository extends JpaRepository<LearningItem, Long>, JpaSpecificationExecutor<LearningItem> {

    Optional<LearningItem> findByKindAndSlug(LearningKind kind, String slug);

    boolean existsByKindAndSlug(LearningKind kind, String slug);

    boolean existsByKindAndSlugAndIdNot(LearningKind kind, String slug, Long id);

    List<LearningItem> findByIdIn(Collection<Long> ids);

    /** Sitemap: [id, kind, slug, updatedAt] of live public items of active owners below the cursor, highest id first. */
    @Query("select i.id, i.kind, i.slug, i.updatedAt from LearningItem i, com.project.quizmasterbackend.models.Organisation o "
            + "where o.id = i.organisationId and o.status = com.project.quizmasterbackend.models.OrganisationStatus.ACTIVE "
            + "and i.status = com.project.quizmasterbackend.learning.LearningStatus.PUBLISHED "
            + "and i.visibility = com.project.quizmasterbackend.learning.LearningVisibility.PUBLIC and i.id < :cursor order by i.id desc")
    List<Object[]> sitemapRows(@Param("cursor") long cursor, Pageable page);
}
