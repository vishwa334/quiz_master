package com.project.quizmasterbackend.payments;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CreatorEarningRepository extends JpaRepository<CreatorEarning, Long>, JpaSpecificationExecutor<CreatorEarning> {

    Optional<CreatorEarning> findByPaymentId(Long paymentId);

    List<CreatorEarning> findBySellerUserIdAndStatus(Long sellerUserId, EarningStatus status);
}
