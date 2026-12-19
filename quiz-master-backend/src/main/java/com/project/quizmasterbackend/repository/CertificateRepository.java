package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.Certificate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CertificateRepository extends JpaRepository<Certificate, Long>, JpaSpecificationExecutor<Certificate> {

    /** The live (ISSUED) certificates of the given attempts, one query for a whole page. */
    @Query("select c from Certificate c where c.attemptId in :ids and c.status = com.project.quizmasterbackend.models.CertificateStatus.ISSUED")
    List<Certificate> findIssuedByAttemptIds(@Param("ids") Collection<Long> attemptIds);

    Optional<Certificate> findByVerificationCode(String verificationCode);

    /** The certificate row locked for the rest of the transaction (two staff revoking it at once). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Certificate c where c.id = :id")
    Optional<Certificate> lockById(@Param("id") Long id);

    /** The given certificate codes that are already used. */
    @Query("select c.verificationCode from Certificate c where c.verificationCode in :codes")
    List<String> existingCodes(@Param("codes") Collection<String> codes);
}
