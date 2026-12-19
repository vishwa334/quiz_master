package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.exceptions.ConflictException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentStateMachinesTest {

    @Test
    void paymentMovesForwardOnly() {
        assertThat(PaymentStatus.CREATED.canMoveTo(PaymentStatus.PENDING)).isTrue();
        assertThat(PaymentStatus.PENDING.canMoveTo(PaymentStatus.PAID)).isTrue();
        assertThat(PaymentStatus.PAID.canMoveTo(PaymentStatus.PARTIALLY_REFUNDED)).isTrue();
        assertThat(PaymentStatus.PAID.canMoveTo(PaymentStatus.REFUNDED)).isTrue();
        assertThat(PaymentStatus.PARTIALLY_REFUNDED.canMoveTo(PaymentStatus.PARTIALLY_REFUNDED)).isTrue();
        assertThat(PaymentStatus.PARTIALLY_REFUNDED.canMoveTo(PaymentStatus.REFUNDED)).isTrue();
        // a late "paid" event repairs a payment that was marked failed or cancelled
        assertThat(PaymentStatus.FAILED.canMoveTo(PaymentStatus.PAID)).isTrue();
        assertThat(PaymentStatus.CANCELLED.canMoveTo(PaymentStatus.PAID)).isTrue();
        // but a received payment is never downgraded, and a refunded one is final
        for (PaymentStatus s : new PaymentStatus[]{PaymentStatus.PENDING, PaymentStatus.FAILED, PaymentStatus.CANCELLED, PaymentStatus.CREATED}) {
            assertThat(PaymentStatus.PAID.canMoveTo(s)).isFalse();
            assertThat(PaymentStatus.REFUNDED.canMoveTo(s)).isFalse();
        }
        assertThat(PaymentStatus.REFUNDED.allowedNext()).isEmpty();
        assertThatThrownBy(() -> PaymentStatus.REFUNDED.requireMoveTo(PaymentStatus.PAID)).isInstanceOf(ConflictException.class);
    }

    @Test
    void onlyPaidAndPartiallyRefundedEntitle() {
        for (PaymentStatus s : PaymentStatus.values()) {
            assertThat(s.entitles()).isEqualTo(s == PaymentStatus.PAID || s == PaymentStatus.PARTIALLY_REFUNDED);
            assertThat(s.open()).isEqualTo(s == PaymentStatus.CREATED || s == PaymentStatus.PENDING);
            assertThat(s.received()).isEqualTo(s.entitles() || s == PaymentStatus.REFUNDED);
        }
    }

    @Test
    void refundMovesRequestedApprovedProcessedOrRejected() {
        assertThat(RefundStatus.REQUESTED.allowedNext()).containsExactlyInAnyOrder(RefundStatus.APPROVED, RefundStatus.REJECTED);
        assertThat(RefundStatus.APPROVED.allowedNext()).containsExactlyInAnyOrder(RefundStatus.PROCESSED, RefundStatus.FAILED);
        assertThat(RefundStatus.PROCESSED.allowedNext()).isEmpty();
        assertThat(RefundStatus.REJECTED.allowedNext()).isEmpty();
        assertThat(RefundStatus.FAILED.allowedNext()).isEmpty();
        assertThatThrownBy(() -> RefundStatus.REJECTED.requireMoveTo(RefundStatus.APPROVED)).isInstanceOf(ConflictException.class);
    }

    @Test
    void earningMovesTowardsPaidOutOrReversed() {
        assertThat(EarningStatus.HELD.canMoveTo(EarningStatus.PAID_OUT)).isTrue();
        assertThat(EarningStatus.PENDING.canMoveTo(EarningStatus.PAID_OUT)).isTrue();
        assertThat(EarningStatus.PAID_OUT.canMoveTo(EarningStatus.REVERSED)).isTrue();
        assertThat(EarningStatus.PAID_OUT.canMoveTo(EarningStatus.HELD)).isFalse();
        assertThat(EarningStatus.REVERSED.allowedNext()).isEmpty();
    }

    @Test
    void paymentReferencesLookLikeQpXxxxXxxx() {
        for (int i = 0; i < 200; i++) assertThat(PaymentRefs.valid(PaymentRefs.next())).isTrue();
        assertThat(PaymentRefs.valid("QP-0O1I-ABCD")).isFalse(); // look-alike characters are never generated, and 0/O/1/I are not in the alphabet
        assertThat(PaymentRefs.valid("qp-ABCD-EFGH")).isFalse();
        assertThat(PaymentRefs.valid(null)).isFalse();
    }
}
