package com.project.quizmasterbackend.email;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmailTemplateHistoryRepository extends JpaRepository<EmailTemplateHistory, Long>, JpaSpecificationExecutor<EmailTemplateHistory> {

    /** The highest version ever saved for the key (0 when none), so versions keep rising after a reset. */
    @Query("select coalesce(max(h.version), 0) from EmailTemplateHistory h where h.templateKey = :key")
    int maxVersion(@Param("key") String key);
}
