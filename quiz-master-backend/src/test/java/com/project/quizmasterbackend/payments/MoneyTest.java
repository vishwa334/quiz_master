package com.project.quizmasterbackend.payments;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyTest {

    @Test
    void commissionRoundsHalfUpToAWholePaisa() {
        assertThat(Money.commission(10_000, new BigDecimal("20.00"))).isEqualTo(2_000);
        assertThat(Money.commission(4_900, new BigDecimal("20.00"))).isEqualTo(980);
        // 0.5 paisa rounds up, 0.49 rounds down
        assertThat(Money.commission(1_050, new BigDecimal("0.50"))).isEqualTo(5);       // 5.25
        assertThat(Money.commission(10_010, new BigDecimal("12.50"))).isEqualTo(1_251);  // 1251.25
        assertThat(Money.commission(1, new BigDecimal("50.00"))).isEqualTo(1);           // 0.5 -> 1
        assertThat(Money.commission(1, new BigDecimal("49.00"))).isZero();               // 0.49 -> 0
        assertThat(Money.commission(333, new BigDecimal("33.33"))).isEqualTo(111);       // 110.9889
    }

    @Test
    void commissionNeverPassesTheAmountAndTheSharesAddUpExactly() {
        assertThat(Money.commission(4_900, new BigDecimal("100.00"))).isEqualTo(4_900);
        assertThat(Money.commission(4_900, BigDecimal.ZERO)).isZero();
        for (long amount : new long[]{1, 7, 99, 1_001, 49_900, 1_234_567}) {
            for (String rate : new String[]{"0", "0.01", "12.34", "20", "33.33", "99.99", "100"}) {
                long fee = Money.commission(amount, new BigDecimal(rate));
                assertThat(fee).isBetween(0L, amount);
            }
        }
    }

    @Test
    void ratesMustBeBetween0And100WithAtMostTwoDecimals() {
        assertThatThrownBy(() -> Money.requireValidRate(new BigDecimal("-0.01"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.requireValidRate(new BigDecimal("100.01"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.requireValidRate(new BigDecimal("20.123"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Money.requireValidRate(null)).isInstanceOf(IllegalArgumentException.class);
        Money.requireValidRate(new BigDecimal("20.10"));
        Money.requireValidRate(new BigDecimal("20.100")); // trailing zeros do not count as decimals
        Money.requireValidRate(BigDecimal.ZERO);
        Money.requireValidRate(new BigDecimal("100"));
    }

    @Test
    void theCreatorsShareOfRefundsIsProportionalAndExactWhenEverythingIsRefunded() {
        long amount = 4_900, seller = 3_920; // 20 % commission
        assertThat(Money.sellerShareOfRefunded(0, amount, seller)).isZero();
        assertThat(Money.sellerShareOfRefunded(2_450, amount, seller)).isEqualTo(1_960); // half
        assertThat(Money.sellerShareOfRefunded(amount, amount, seller)).isEqualTo(seller);
        // refunds in pieces never take back more than the creator earned
        long total = 0, sellerBack = 0;
        for (long piece : new long[]{1_000, 1_000, 1_000, 1_000, 900}) {
            total += piece;
            sellerBack = Money.sellerShareOfRefunded(total, amount, seller);
        }
        assertThat(sellerBack).isEqualTo(seller);
        assertThat(Money.sellerShareOfRefunded(5, 0, 0)).isZero(); // no division by zero
    }

    @Test
    void formatsPaiseAsRupeesWithTwoDecimals() {
        assertThat(Money.plain(49_900)).isEqualTo("499.00");
        assertThat(Money.plain(5)).isEqualTo("0.05");
        assertThat(Money.text(49_900, "INR")).isEqualTo("INR 499.00");
    }
}
