package com.tradingapp.orders.venue.paper;

import com.tradingapp.orders.domain.ExecutionVenue;
import com.tradingapp.orders.domain.Fees;
import com.tradingapp.orders.domain.Instrument;
import com.tradingapp.orders.domain.InstrumentCatalog;
import com.tradingapp.orders.domain.Order;
import com.tradingapp.orders.domain.OrderRequest;
import com.tradingapp.orders.domain.OrderStatus;
import com.tradingapp.orders.domain.OrderType;
import com.tradingapp.orders.domain.Portfolio;
import com.tradingapp.orders.domain.Position;
import com.tradingapp.orders.domain.Side;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The paper-trading engine: no broker, no exchange, nothing real (E2-S2). In memory, so it resets
 * when the service restarts.
 *
 * <p>Rules: a market order fills at the reference price, up to {@link #MAX_FILL} shares at once (the
 * rest stays open, PARTIALLY_FILLED). A limit order fills at the reference price if that is at or
 * better than its limit and the market is open; otherwise it stays PENDING. Open buys reserve
 * buying power; open sells reserve shares. Every user gets a paper account with starting cash.
 */
@Component
public class PaperTradingVenue implements ExecutionVenue {

    /** Shares that fill at once; larger market orders fill partially. Simulated liquidity. */
    static final BigDecimal MAX_FILL = new BigDecimal("1000");

    private final InstrumentCatalog instruments;
    private final MarketHours marketHours;
    private final Clock clock;
    private final BigDecimal startingCash;
    private final Map<String, Account> accounts = new ConcurrentHashMap<>();
    private final Map<String, Order> orders = new ConcurrentHashMap<>();

    public PaperTradingVenue(
            InstrumentCatalog instruments,
            MarketHours marketHours,
            Clock clock,
            @Value("${orders.paper.starting-cash:10000.00}") BigDecimal startingCash) {
        this.instruments = instruments;
        this.marketHours = marketHours;
        this.clock = clock;
        this.startingCash = startingCash;
        PaperSeed.load(this, clock.instant());
    }

    /** A user's paper account: cash and shares held. */
    static final class Account {
        BigDecimal cash;
        final Map<String, Position> positions = new HashMap<>();

        Account(BigDecimal cash) {
            this.cash = cash;
        }
    }

    @Override
    public synchronized Portfolio portfolio(String userId) {
        Account a = account(userId);
        BigDecimal reserved = BigDecimal.ZERO;
        Map<String, BigDecimal> reservedShares = new HashMap<>();
        for (Order o : orders.values()) {
            if (!o.userId().equals(userId) || !OrderStatus.OPEN.contains(o.status())) continue;
            if (o.side() == Side.BUY) {
                BigDecimal amount = o.remainingQuantity().multiply(reservePrice(o));
                reserved = reserved.add(amount).add(Fees.on(amount));
            } else {
                reservedShares.merge(o.symbol(), o.remainingQuantity(), BigDecimal::add);
            }
        }
        List<Position> positions = a.positions.values().stream()
                .sorted(Comparator.comparing(Position::symbol))
                .toList();
        List<Position> sellable = positions.stream()
                .map(p -> new Position(
                        p.symbol(),
                        p.quantity().subtract(reservedShares.getOrDefault(p.symbol(), BigDecimal.ZERO)),
                        p.averageCost()))
                .toList();
        return new Portfolio("USD", a.cash, Fees.money(a.cash.subtract(reserved)), positions, sellable);
    }

    @Override
    public synchronized Order submit(String userId, OrderRequest r) {
        Instrument instrument = instruments.find(r.symbol()).orElseThrow();
        Instant now = clock.instant();
        BigDecimal price = instrument.referencePrice();
        boolean marketable = r.type() == OrderType.MARKET
                || (r.side() == Side.BUY ? price.compareTo(r.limitPrice()) <= 0 : price.compareTo(r.limitPrice()) >= 0);
        BigDecimal fill = marketable && marketHours.isOpen(now) ? r.quantity().min(MAX_FILL) : BigDecimal.ZERO;

        Order order = new Order(
                "ord_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16),
                userId,
                r.symbol(),
                r.side(),
                r.type(),
                r.quantity(),
                r.limitPrice(),
                OrderStatus.PENDING,
                BigDecimal.ZERO,
                null,
                BigDecimal.ZERO.setScale(2),
                BigDecimal.ZERO.setScale(2),
                instrument.currency(),
                now,
                now);
        order = fill(order, fill, price, now);
        orders.put(order.id(), order);
        return order;
    }

    @Override
    public synchronized Order cancel(String userId, String orderId) {
        Order order = orders.get(orderId);
        Order cancelled = order.withStatus(OrderStatus.CANCELLED, clock.instant());
        orders.put(orderId, cancelled);
        return cancelled;
    }

    @Override
    public List<Order> orders(String userId) {
        return orders.values().stream()
                .filter(o -> o.userId().equals(userId))
                .sorted(Comparator.comparing(Order::createdAt).reversed().thenComparing(Order::id))
                .toList();
    }

    @Override
    public Optional<Order> find(String orderId) {
        return Optional.ofNullable(orders.get(orderId));
    }

    // --- used by PaperSeed -----------------------------------------------------------------------

    synchronized void seedAccount(String userId, BigDecimal cash, List<Position> positions) {
        Account a = new Account(cash);
        positions.forEach(p -> a.positions.put(p.symbol(), p));
        accounts.put(userId, a);
    }

    void seedOrder(Order order) {
        orders.put(order.id(), order);
    }

    // --- internals ------------------------------------------------------------------------------

    private Account account(String userId) {
        return accounts.computeIfAbsent(userId, id -> new Account(startingCash));
    }

    /** The price an open buy reserves: its limit, or the reference price for a market order. */
    private BigDecimal reservePrice(Order o) {
        if (o.limitPrice() != null) return o.limitPrice();
        return instruments.find(o.symbol()).map(Instrument::referencePrice).orElse(BigDecimal.ZERO);
    }

    /** Applies a fill of {@code qty} at {@code price} to the order and the user's account. */
    private Order fill(Order o, BigDecimal qty, BigDecimal price, Instant at) {
        if (qty.signum() <= 0) return o;
        Account a = account(o.userId());
        BigDecimal amount = Fees.money(qty.multiply(price));
        BigDecimal fees = Fees.on(amount);
        Position held = a.positions.get(o.symbol());
        if (o.side() == Side.BUY) {
            a.cash = a.cash.subtract(amount).subtract(fees);
            BigDecimal oldQty = held == null ? BigDecimal.ZERO : held.quantity();
            BigDecimal oldCost =
                    held == null ? BigDecimal.ZERO : held.quantity().multiply(held.averageCost());
            BigDecimal newQty = oldQty.add(qty);
            BigDecimal avg = oldCost.add(qty.multiply(price)).divide(newQty, 4, RoundingMode.HALF_UP);
            a.positions.put(o.symbol(), new Position(o.symbol(), newQty, avg));
        } else {
            a.cash = a.cash.add(amount).subtract(fees);
            BigDecimal left = held.quantity().subtract(qty);
            if (left.signum() == 0) a.positions.remove(o.symbol());
            else a.positions.put(o.symbol(), new Position(o.symbol(), left, held.averageCost()));
        }
        BigDecimal filled = o.filledQuantity().add(qty);
        OrderStatus status = filled.compareTo(o.quantity()) >= 0 ? OrderStatus.FILLED : OrderStatus.PARTIALLY_FILLED;
        BigDecimal total = o.side() == Side.BUY ? amount.add(fees) : amount.subtract(fees);
        return new Order(
                o.id(),
                o.userId(),
                o.symbol(),
                o.side(),
                o.type(),
                o.quantity(),
                o.limitPrice(),
                status,
                filled,
                price,
                o.fees().add(fees),
                o.total().add(total),
                o.currency(),
                o.createdAt(),
                at);
    }
}
