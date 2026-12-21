package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.models.Quiz;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * A creator cannot put a paid quiz on sale (publish it, or add a price to a published quiz) while Stripe is the gateway and their payout
 * account is not ready: 409 PAYOUT_ACCOUNT_REQUIRED. Free quizzes, the platform's own quizzes and DEMO mode are never blocked.
 */
@Component
public class PublishPayoutGuard {

    private final PayoutService payouts;
    private final SellerResolver sellers;

    public PublishPayoutGuard(PayoutService payouts, SellerResolver sellers) {
        this.payouts = payouts;
        this.sellers = sellers;
    }

    public void require(Quiz quiz, long pricePaise) {
        if (pricePaise <= 0 || payouts.gatewayType() != GatewayType.STRIPE) return;
        SellerResolver.Seller seller = sellers.of(quiz);
        if (seller.kind() == SellerResolver.Kind.CREATOR && !payouts.ready(seller.userId())) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYOUT_ACCOUNT_REQUIRED",
                    "Connect your payout account before you publish a paid quiz, so we can pay you for sales.");
        }
    }
}
