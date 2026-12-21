package com.project.quizmasterbackend.payments;

/** Where a refund came from: the student asked for it, an admin made it directly, or the gateway told us (a Stripe dashboard refund). */
public enum RefundOrigin {
    REQUEST, ADMIN, GATEWAY
}
