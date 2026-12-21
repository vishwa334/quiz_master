package com.project.quizmasterbackend.email;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface EmailAttemptRepository extends JpaRepository<EmailAttempt, Long> {

    List<EmailAttempt> findByOutboxIdOrderByAttemptNoAsc(Long outboxId);

    /** Successful sends of one provider since the start of the day (for the daily cap and the config screen). */
    @Query("select count(a) from EmailAttempt a where a.provider = :provider and a.outcome = "
            + "com.project.quizmasterbackend.email.AttemptOutcome.SUCCESS and a.startedAt >= :since")
    long countSuccessSince(@Param("provider") String provider, @Param("since") Instant since);
}
