package com.tradingapp.orders.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * An order and its execution state.
 *
 * @param limitPrice null for market orders
 * @param averageFillPrice null until something fills
 * @param fees charged on what filled
 * @param total what filled plus fees for a buy, minus fees for a sell; zero until something fills
 */
public record Order(
        String id,
        String userId,
        String symbol,
        Side side,
        OrderType type,
        BigDecimal quantity,
        BigDecimal limitPrice,
        OrderStatus status,
        BigDecimal filledQuantity,
        BigDecimal averageFillPrice,
        BigDecimal fees,
        BigDecimal total,
        String currency,
        Instant createdAt,
        Instant updatedAt) {

    public BigDecimal remainingQuantity() {
        return quantity.subtract(filledQuantity);
    }

    public Order withStatus(OrderStatus newStatus, Instant at) {
        return new Order(
                id,
                userId,
                symbol,
                side,
                type,
                quantity,
                limitPrice,
                newStatus,
                filledQuantity,
                averageFillPrice,
                fees,
                total,
                currency,
                createdAt,
                at);
    }
}
