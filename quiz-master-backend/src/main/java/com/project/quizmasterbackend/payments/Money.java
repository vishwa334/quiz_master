package com.project.quizmasterbackend.payments;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Money rules in one place. Amounts are whole paise (long), never floating point. Every division rounds HALF_UP to a whole paisa
 * (0.5 paisa and above rounds up). The commission of a sale is {@code round(amount x rate / 100)}; the creator gets the rest, so the two
 * always add up to the amount paid exactly. A refund takes back the creator's share in proportion: the creator's refunded total after
 * a refund is {@code round(totalRefunded x sellerAmount / amount)}, which is exact once everything is refunded.
 */
public final class Money {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Money() {
    }

    /** The platform's commission on a sale: amount x rate% rounded HALF_UP to a paisa. The rate is a percentage with at most 2 decimals, 0-100. */
    public static long commission(long amountPaise, BigDecimal ratePercent) {
        if (amountPaise < 0) throw new IllegalArgumentException("Amount cannot be negative");
        requireValidRate(ratePercent);
        long c = BigDecimal.valueOf(amountPaise).multiply(ratePercent).divide(HUNDRED, 0, RoundingMode.HALF_UP).longValueExact();
        return Math.min(c, amountPaise);
    }

    /** value x numerator / denominator, rounded HALF_UP (0 when the denominator is 0). */
    public static long proportion(long value, long numerator, long denominator) {
        if (denominator == 0) return 0;
        return BigDecimal.valueOf(value).multiply(BigDecimal.valueOf(numerator))
                .divide(BigDecimal.valueOf(denominator), 0, RoundingMode.HALF_UP).longValueExact();
    }

    /** The creator's share of a refund so far: totalRefunded of amount, applied to the creator's amount. */
    public static long sellerShareOfRefunded(long totalRefundedPaise, long amountPaise, long sellerAmountPaise) {
        return proportion(sellerAmountPaise, totalRefundedPaise, amountPaise);
    }

    public static void requireValidRate(BigDecimal ratePercent) {
        if (ratePercent == null) throw new IllegalArgumentException("Rate is required");
        if (ratePercent.signum() < 0 || ratePercent.compareTo(HUNDRED) > 0) throw new IllegalArgumentException("Rate must be between 0 and 100");
        if (ratePercent.stripTrailingZeros().scale() > 2) throw new IllegalArgumentException("Rate can have at most 2 decimals");
    }

    /** "499.00" for 49900 paise. */
    public static String plain(long paise) {
        return BigDecimal.valueOf(paise, 2).toPlainString();
    }

    /** "INR 499.00". */
    public static String text(long paise, String currency) {
        return (currency == null ? "INR" : currency) + " " + plain(paise);
    }
}
