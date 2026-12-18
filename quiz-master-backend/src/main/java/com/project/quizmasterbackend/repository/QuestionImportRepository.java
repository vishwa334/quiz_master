package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.QuestionImport;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

/** Every query that serves a request includes organisation_id (another organisation's import is a 404). */
public interface QuestionImportRepository extends JpaRepository<QuestionImport, Long>, JpaSpecificationExecutor<QuestionImport> {

    Optional<QuestionImport> findByIdAndOrganisationId(Long id, Long organisationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from QuestionImport i where i.id = :id and i.organisationId = :orgId")
    Optional<QuestionImport> findForUpdate(@Param("id") long id, @Param("orgId") long orgId);

    /** Scheduler: PREVIEWED imports older than 24 h become EXPIRED. @return rows changed */
    @Modifying
    @Query("update QuestionImport i set i.status = com.project.quizmasterbackend.models.ImportStatus.EXPIRED "
            + "where i.status = com.project.quizmasterbackend.models.ImportStatus.PREVIEWED and i.expiresAt <= :now")
    int expirePreviewed(@Param("now") Instant now);
}
