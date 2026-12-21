package com.project.quizmasterbackend.payments;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RefundRepository extends JpaRepository<Refund, Long>, JpaSpecificationExecutor<Refund> {

    /** Just the payment id of a refund (a scalar, so no refund is loaded before the payment row is locked). */
    @Query("select r.paymentId from Refund r where r.id = :id")
    Optional<Long> paymentIdOf(@Param("id") long id);

    List<Refund> findByPaymentIdOrderByIdDesc(Long paymentId);

    List<Refund> findByPaymentIdInOrderByIdDesc(Collection<Long> paymentIds);

    Optional<Refund> findByPaymentIdAndStatus(Long paymentId, RefundStatus status);

    /** Amount reserved by refunds that are approved but not finished yet (they count against the payment like processed ones). */
    @Query("select coalesce(sum(r.amountPaise), 0) from Refund r where r.paymentId = :paymentId and r.status = com.project.quizmasterbackend.payments.RefundStatus.APPROVED")
    long approvedInFlight(@Param("paymentId") long paymentId);
}
