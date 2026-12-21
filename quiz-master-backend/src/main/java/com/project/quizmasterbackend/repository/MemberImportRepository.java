package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.MemberImport;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Every query that serves a request includes organisation_id (another college's id is a 404). */
public interface MemberImportRepository extends JpaRepository<MemberImport, Long>, JpaSpecificationExecutor<MemberImport> {

    Optional<MemberImport> findByIdAndOrganisationId(Long id, Long organisationId);

    /** Row lock: commit, cancel and the credentials download cannot run twice at the same time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from MemberImport i where i.id = :id and i.organisationId = :orgId")
    Optional<MemberImport> findForUpdate(@Param("id") long id, @Param("orgId") long orgId);

    /** Scheduler: PREVIEWED imports older than 24 h become EXPIRED. @return rows changed */
    @Modifying
    @Query("update MemberImport i set i.status = com.project.quizmasterbackend.models.ImportStatus.EXPIRED "
            + "where i.status = com.project.quizmasterbackend.models.ImportStatus.PREVIEWED and i.expiresAt <= :now")
    int expirePreviewed(@Param("now") Instant now);

    /** Scheduler: ids of imports whose one-time credentials are older than 24 h and were never downloaded. */
    @Query("select i.id from MemberImport i where i.credentialsState = com.project.quizmasterbackend.models.CredentialsState.AVAILABLE "
            + "and i.credentialsExpiresAt <= :now")
    List<Long> findCredentialsDue(@Param("now") Instant now);

    @Modifying
    @Query("update MemberImport i set i.credentialsState = com.project.quizmasterbackend.models.CredentialsState.EXPIRED "
            + "where i.id in :ids")
    int markCredentialsExpired(@Param("ids") List<Long> ids);
}
