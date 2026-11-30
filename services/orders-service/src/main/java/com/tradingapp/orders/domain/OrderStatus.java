package com.tradingapp.orders.domain;

import java.util.Set;

public enum OrderStatus {
    PENDING,
    PARTIALLY_FILLED,
    FILLED,
    CANCELLED,
    REJECTED;

    /** Statuses an order can still be cancelled from. */
    public static final Set<OrderStatus> OPEN = Set.of(PENDING, PARTIALLY_FILLED);
}
