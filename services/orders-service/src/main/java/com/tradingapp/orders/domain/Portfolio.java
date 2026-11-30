package com.tradingapp.orders.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * The user's paper-trading account at the venue.
 *
 * @param buyingPower cash minus what open buy orders have reserved
 * @param positions with {@code quantity} as held; open sell orders reserve part of it (see {@link
 *     #sellable})
 */
public record Portfolio(
        String currency, BigDecimal cash, BigDecimal buyingPower, List<Position> positions, List<Position> sellable) {

    public BigDecimal held(String symbol) {
        return quantityOf(positions, symbol);
    }

    public BigDecimal sellableQuantity(String symbol) {
        return quantityOf(sellable, symbol);
    }

    private static BigDecimal quantityOf(List<Position> list, String symbol) {
        return list.stream()
                .filter(p -> p.symbol().equals(symbol))
                .map(Position::quantity)
                .findFirst()
                .orElse(BigDecimal.ZERO);
    }
}
