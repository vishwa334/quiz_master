package com.project.quizmasterbackend.email;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EmailTemplateRepository extends JpaRepository<EmailTemplate, String> {

    /** Saves and resets of one template lock its row (or nothing when it has none yet; the unique key then settles a race). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from EmailTemplate t where t.key = :key")
    Optional<EmailTemplate> lockByKey(@Param("key") String key);
}
