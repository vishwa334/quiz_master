package com.project.quizmasterbackend.payments;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A gateway (webhook) event that was processed. The unique event id makes a repeated delivery harmless; only a hash of the payload is kept. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "payment_event")
public class PaymentEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_id")
    private Long paymentId;

    @Column(name = "gateway_event_id", nullable = false, updatable = false)
    private String gatewayEventId;

    @Column(name = "type", nullable = false, updatable = false)
    private String type;

    @Column(name = "payload_hash", nullable = false, updatable = false)
    private String payloadHash;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt = Instant.now();
}
