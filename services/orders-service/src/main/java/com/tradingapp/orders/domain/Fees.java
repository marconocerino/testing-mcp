package com.tradingapp.orders.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Paper-trading fees: 0.10% of the amount, at least $1.00. */
public final class Fees {

    static final BigDecimal RATE = new BigDecimal("0.001");
    static final BigDecimal MINIMUM = new BigDecimal("1.00");

    private Fees() {}

    public static BigDecimal on(BigDecimal amount) {
        if (amount.signum() <= 0) return BigDecimal.ZERO.setScale(2);
        return amount.multiply(RATE).setScale(2, RoundingMode.HALF_UP).max(MINIMUM);
    }

    public static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
