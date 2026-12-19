package com.project.quizmasterbackend.payments;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PayoutAccountRepository extends JpaRepository<PayoutAccount, Long> {

    Optional<PayoutAccount> findByStripeAccountId(String stripeAccountId);
}
