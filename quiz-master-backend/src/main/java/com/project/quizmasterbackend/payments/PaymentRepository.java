package com.project.quizmasterbackend.payments;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {

    Optional<Payment> findByPublicRef(String publicRef);

    /** Locks the row for the rest of the transaction: refunds and webhook events of one payment run one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> lockById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.publicRef = :ref")
    Optional<Payment> lockByPublicRef(@Param("ref") String ref);

    Optional<Payment> findByGatewaySessionId(String sessionId);

    Optional<Payment> findByGatewayPaymentIntentId(String paymentIntentId);

    /** The buyer's open checkout of a quiz (at most one, by a unique index). */
    @Query("select p from Payment p where p.userId = :userId and p.quizId = :quizId and p.status in (com.project.quizmasterbackend.payments.PaymentStatus.CREATED, com.project.quizmasterbackend.payments.PaymentStatus.PENDING)")
    Optional<Payment> findOpen(@Param("userId") long userId, @Param("quizId") long quizId);

    @Query("select count(p) > 0 from Payment p where p.userId = :userId and p.quizId = :quizId and p.status in (com.project.quizmasterbackend.payments.PaymentStatus.PAID, com.project.quizmasterbackend.payments.PaymentStatus.PARTIALLY_REFUNDED)")
    boolean hasEntitlement(@Param("userId") long userId, @Param("quizId") long quizId);

    @Query("select p.quizId from Payment p where p.userId = :userId and p.quizId in :quizIds and p.status in (com.project.quizmasterbackend.payments.PaymentStatus.PAID, com.project.quizmasterbackend.payments.PaymentStatus.PARTIALLY_REFUNDED)")
    Collection<Long> entitledQuizIds(@Param("userId") long userId, @Param("quizIds") Collection<Long> quizIds);

    boolean existsByQuizId(Long quizId);
}
