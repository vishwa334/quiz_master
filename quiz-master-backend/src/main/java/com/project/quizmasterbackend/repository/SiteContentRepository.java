package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.SiteContent;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SiteContentRepository extends JpaRepository<SiteContent, Long> {

    List<SiteContent> findByPage(String page);

    Optional<SiteContent> findByPageAndSection(String page, String section);

    /** Row lock for writes, so two admins publishing at once cannot produce the same version twice. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SiteContent s where s.page = :page and s.section = :section")
    Optional<SiteContent> lockByPageAndSection(@Param("page") String page, @Param("section") String section);
}
