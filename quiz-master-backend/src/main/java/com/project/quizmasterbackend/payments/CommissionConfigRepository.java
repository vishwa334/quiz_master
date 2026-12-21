package com.project.quizmasterbackend.payments;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface CommissionConfigRepository extends JpaRepository<CommissionConfig, Long>, JpaSpecificationExecutor<CommissionConfig> {

    @Query("select c from CommissionConfig c where c.sellerUserId is null")
    Optional<CommissionConfig> findDefault();

    Optional<CommissionConfig> findBySellerUserId(Long sellerUserId);
}
