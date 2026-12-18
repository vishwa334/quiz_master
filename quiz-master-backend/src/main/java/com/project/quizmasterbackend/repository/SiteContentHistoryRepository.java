package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.SiteContentHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface SiteContentHistoryRepository
        extends JpaRepository<SiteContentHistory, Long>, JpaSpecificationExecutor<SiteContentHistory> {

    Optional<SiteContentHistory> findBySiteContentIdAndVersion(Long siteContentId, int version);
}
