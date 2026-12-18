package com.project.quizmasterbackend.email;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface EmailOutboxRepository extends JpaRepository<EmailOutbox, Long>, JpaSpecificationExecutor<EmailOutbox> {

    /**
     * Claims due rows: the row locks are taken with FOR UPDATE SKIP LOCKED, so two dispatchers (threads or servers)
     * running at the same time never get the same row. Must be called inside a (short) transaction that also marks
     * the rows SENDING before it commits.
     */
    @Query(value = "SELECT * FROM email_outbox WHERE status IN ('QUEUED','RETRYING') AND next_attempt_at <= :now "
            + "ORDER BY next_attempt_at, id LIMIT :batch FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<EmailOutbox> claimDue(@Param("now") Instant now, @Param("batch") int batch);

    /** Rows stuck in SENDING since before the cutoff (crash recovery); locked the same way. */
    @Query(value = "SELECT * FROM email_outbox WHERE status = 'SENDING' AND claimed_at < :cutoff "
            + "ORDER BY id LIMIT :batch FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<EmailOutbox> lockStuck(@Param("cutoff") Instant cutoff, @Param("batch") int batch);

    /** Admin actions and result recording lock the row so they cannot race the dispatcher. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from EmailOutbox e where e.id = :id")
    Optional<EmailOutbox> findForUpdate(@Param("id") long id);

    Optional<EmailOutbox> findByDedupeKey(String dedupeKey);
}
