package com.tradingapp.orders.venue.paper;

import com.tradingapp.orders.domain.Order;
import com.tradingapp.orders.domain.OrderStatus;
import com.tradingapp.orders.domain.OrderType;
import com.tradingapp.orders.domain.Position;
import com.tradingapp.orders.domain.Side;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Starting paper accounts and order history for the mock users, one order in every status so each
 * is queryable. Dates are relative to the service's start. All invented (CLAUDE.md rule 6).
 */
final class PaperSeed {

    private PaperSeed() {}

    static void load(PaperTradingVenue venue, Instant now) {
        venue.seedAccount(
                "user-1",
                new BigDecimal("25000.00"),
                List.of(
                        new Position("ALPN", new BigDecimal("52"), new BigDecimal("120.1000")),
                        new Position("CRSL", new BigDecimal("12"), new BigDecimal("70.0000")),
                        new Position("VELO", new BigDecimal("37"), new BigDecimal("52.0000"))));
        venue.seedAccount(
                "user-2",
                new BigDecimal("10000.00"),
                List.of(new Position("MERI", new BigDecimal("40"), new BigDecimal("45.2000"))));
        venue.seedAccount("user-3", new BigDecimal("5000.00"), List.of());

        Instant d = now.truncatedTo(ChronoUnit.MINUTES).minus(Duration.ofDays(1));
        order(
                venue,
                "ord_seed_u1_1",
                "user-1",
                "ALPN",
                Side.BUY,
                OrderType.MARKET,
                "10",
                null,
                OrderStatus.FILLED,
                "10",
                "128.55",
                d.minus(Duration.ofDays(2)));
        order(
                venue,
                "ord_seed_u1_2",
                "user-1",
                "VELO",
                Side.SELL,
                OrderType.LIMIT,
                "5",
                "58.00",
                OrderStatus.PENDING,
                "0",
                null,
                d.minus(Duration.ofDays(2)).plus(Duration.ofHours(2)));
        order(
                venue,
                "ord_seed_u1_3",
                "user-1",
                "NRTH",
                Side.BUY,
                OrderType.MARKET,
                "20",
                null,
                OrderStatus.REJECTED,
                "0",
                null,
                d.minus(Duration.ofDays(3)));
        order(
                venue,
                "ord_seed_u1_4",
                "user-1",
                "MERI",
                Side.BUY,
                OrderType.LIMIT,
                "3",
                "45.00",
                OrderStatus.CANCELLED,
                "0",
                null,
                d.minus(Duration.ofDays(4)));
        order(
                venue,
                "ord_seed_u1_5",
                "user-1",
                "CRSL",
                Side.SELL,
                OrderType.LIMIT,
                "8",
                "72.00",
                OrderStatus.PARTIALLY_FILLED,
                "4",
                "72.02",
                d.minus(Duration.ofDays(5)));
        order(
                venue,
                "ord_seed_u1_6",
                "user-1",
                "ALPN",
                Side.BUY,
                OrderType.MARKET,
                "2",
                null,
                OrderStatus.FILLED,
                "2",
                "128.40",
                d.minus(Duration.ofDays(6)));
        order(
                venue,
                "ord_seed_u1_7",
                "user-1",
                "VELO",
                Side.BUY,
                OrderType.MARKET,
                "12",
                null,
                OrderStatus.FILLED,
                "12",
                "54.15",
                d.minus(Duration.ofDays(7)));
        order(
                venue,
                "ord_seed_u2_1",
                "user-2",
                "MERI",
                Side.BUY,
                OrderType.MARKET,
                "40",
                null,
                OrderStatus.FILLED,
                "40",
                "45.20",
                d.minus(Duration.ofDays(10)));
    }

    private static void order(
            PaperTradingVenue venue,
            String id,
            String userId,
            String symbol,
            Side side,
            OrderType type,
            String quantity,
            String limitPrice,
            OrderStatus status,
            String filled,
            String fillPrice,
            Instant at) {
        BigDecimal qty = new BigDecimal(filled);
        BigDecimal price = fillPrice == null ? null : new BigDecimal(fillPrice);
        BigDecimal amount = price == null
                ? BigDecimal.ZERO.setScale(2)
                : com.tradingapp.orders.domain.Fees.money(qty.multiply(price));
        BigDecimal fees = com.tradingapp.orders.domain.Fees.on(amount);
        BigDecimal total = amount.signum() == 0 ? amount : side == Side.BUY ? amount.add(fees) : amount.subtract(fees);
        venue.seedOrder(new Order(
                id,
                userId,
                symbol,
                side,
                type,
                new BigDecimal(quantity),
                limitPrice == null ? null : new BigDecimal(limitPrice),
                status,
                qty,
                price,
                fees,
                total,
                "USD",
                at,
                at));
    }
}
