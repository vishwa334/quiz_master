package com.project.quizmasterbackend.payments;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/** The platform's commission rate in percent: the row without a seller is the default, a row with a seller is that creator's override. */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "commission_config")
public class CommissionConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "seller_user_id", updatable = false)
    private Long sellerUserId;

    @Column(name = "rate", nullable = false)
    private BigDecimal rate;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
