package com.project.quizmasterbackend.repository;

import com.project.quizmasterbackend.models.AuthToken;
import com.project.quizmasterbackend.models.AuthTokenPurpose;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface AuthTokenRepository extends JpaRepository<AuthToken, Long> {

    /**
     * Uses the token: sets used_at on the row that matches hash and purpose, is still unused and has not expired. The single UPDATE
     * is the race-free guard: of two simultaneous uses exactly one gets 1 back.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update AuthToken t set t.usedAt = :now where t.tokenHash = :hash and t.purpose = :purpose and t.usedAt is null and t.expiresAt > :now")
    int markUsed(@Param("hash") String hash, @Param("purpose") AuthTokenPurpose purpose, @Param("now") Instant now);

    /** Invalidates the user's older unused tokens of this purpose (a new request replaces them). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update AuthToken t set t.usedAt = :now where t.userId = :userId and t.purpose = :purpose and t.usedAt is null")
    int invalidateOpen(@Param("userId") long userId, @Param("purpose") AuthTokenPurpose purpose, @Param("now") Instant now);

    Optional<AuthToken> findByTokenHash(String tokenHash);

    /** Removes tokens that expired long ago (hourly clean-up). */
    @Modifying
    @Query("delete from AuthToken t where t.expiresAt < :before")
    int deleteExpiredBefore(@Param("before") Instant before);
}
