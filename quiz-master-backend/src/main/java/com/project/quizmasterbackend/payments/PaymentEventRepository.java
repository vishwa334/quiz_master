package com.project.quizmasterbackend.payments;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, Long> {

    /**
     * Records the event unless it was recorded before; 1 = new (process it), 0 = already seen (ignore it). The unique event id and
     * this single statement make two simultaneous deliveries of one event process once.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "insert into payment_event (gateway_event_id, type, payload_hash) values (:id, :type, :hash) on conflict (gateway_event_id) do nothing",
            nativeQuery = true)
    int insertIfNew(@Param("id") String id, @Param("type") String type, @Param("hash") String hash);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update PaymentEvent e set e.paymentId = :paymentId where e.gatewayEventId = :id")
    int attach(@Param("id") String id, @Param("paymentId") long paymentId);

    long countByGatewayEventId(String gatewayEventId);
}
