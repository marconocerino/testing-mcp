package com.tradingapp.orders.service;

import com.tradingapp.orders.api.ApiException;
import com.tradingapp.orders.api.ErrorCode;
import com.tradingapp.orders.context.RequestContext;
import com.tradingapp.orders.domain.ExecutionVenue;
import com.tradingapp.orders.domain.Fees;
import com.tradingapp.orders.domain.Instrument;
import com.tradingapp.orders.domain.InstrumentCatalog;
import com.tradingapp.orders.domain.Order;
import com.tradingapp.orders.domain.OrderError;
import com.tradingapp.orders.domain.OrderRequest;
import com.tradingapp.orders.domain.OrderStatus;
import com.tradingapp.orders.domain.OrderType;
import com.tradingapp.orders.domain.OrderWarning;
import com.tradingapp.orders.domain.Portfolio;
import com.tradingapp.orders.domain.Side;
import com.tradingapp.orders.venue.paper.MarketHours;
import com.tradingapp.orders.verifier.Digests;
import com.tradingapp.orders.verifier.Verifier;
import com.tradingapp.orders.verifier.VerifierGate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Orders for the calling user (E2-S2): preview, place, list and cancel.
 *
 * <ul>
 *   <li>Preview validates and estimates; it places nothing.
 *   <li>Place needs a preview of the same user, less than {@link #PREVIEW_TTL} old and not used
 *       yet, and an idempotency key; the order is validated again against the account as it is now.
 *   <li>Place and cancel pass the verifier's pre-action check first (fail closed); preview, place
 *       and cancel are recorded as blocks with digests only.
 * </ul>
 *
 * <p>No agent or MCP tool reaches {@link #place} or {@link #cancel}: they are called only from the
 * API the locked order ticket uses (CLAUDE.md rule 4).
 */
@Service
public class OrderService {

    public static final Duration PREVIEW_TTL = Duration.ofMinutes(2);

    /** Warn when a buy uses more than this share of the buying power. */
    static final BigDecimal LARGE_ORDER_SHARE = new BigDecimal("0.5");

    /** Warn when a limit is further than this from the reference price. */
    static final BigDecimal FAR_LIMIT = new BigDecimal("0.10");

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{8,128}");

    private final ExecutionVenue venue;
    private final InstrumentCatalog instruments;
    private final MarketHours marketHours;
    private final VerifierGate verifier;
    private final Clock clock;

    private final Map<String, StoredPreview> previews = new ConcurrentHashMap<>();
    private final Map<String, Placed> placedByKey = new ConcurrentHashMap<>();
    private final Map<String, Object> userLocks = new ConcurrentHashMap<>();

    public OrderService(
            ExecutionVenue venue,
            InstrumentCatalog instruments,
            MarketHours marketHours,
            VerifierGate verifier,
            Clock clock) {
        this.venue = venue;
        this.instruments = instruments;
        this.marketHours = marketHours;
        this.verifier = verifier;
        this.clock = clock;
    }

    /** The values the user saw and confirms; place uses exactly these. */
    public record Preview(
            String previewId,
            Instant expiresAt,
            OrderRequest request,
            String instrumentName,
            String currency,
            BigDecimal estimatedPrice,
            BigDecimal estimatedAmount,
            BigDecimal estimatedFees,
            BigDecimal estimatedTotal,
            BigDecimal resultingPosition,
            BigDecimal resultingBuyingPower,
            List<OrderWarning> warnings) {}

    private record StoredPreview(String userId, Preview preview, Instant createdAt, String blockId, boolean used) {
        StoredPreview markUsed() {
            return new StoredPreview(userId, preview, createdAt, blockId, true);
        }
    }

    private record Placed(String previewId, String orderId) {}

    /** The result of a place call; {@code replayed} when the idempotency key was seen before. */
    public record Placement(Order order, boolean replayed) {}

    // --- preview ---------------------------------------------------------------------------------

    public Preview preview(RequestContext ctx, OrderRequest request) {
        Evaluation e = evaluate(ctx.userId(), request);
        if (!e.errors().isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The order is not valid.", e.errors());
        }
        Instant now = clock.instant();
        String id = "prv_" + UUID.randomUUID().toString().replace("-", "");
        Preview preview = new Preview(
                id,
                now.plus(PREVIEW_TTL),
                e.request(),
                e.instrument().name(),
                e.instrument().currency(),
                e.price(),
                e.amount(),
                e.fees(),
                e.total(),
                e.resultingPosition(),
                e.resultingBuyingPower(),
                e.warnings());
        String blockId = verifier.record(new Verifier.Block(
                "orders.preview",
                ctx.requestId(),
                Digests.of(ctx.userId()),
                Digests.of(e.request()),
                Digests.of(preview),
                List.of()));
        previews.put(id, new StoredPreview(ctx.userId(), preview, now, blockId, false));
        return preview;
    }

    // --- place -----------------------------------------------------------------------------------

    public Placement place(RequestContext ctx, String previewId, String idempotencyKey) {
        if (idempotencyKey == null || !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw new ApiException(
                    ErrorCode.INVALID_REQUEST, "An Idempotency-Key header (8 to 128 characters) is required.");
        }
        if (previewId == null || previewId.isBlank()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "'previewId' is required.");
        }
        synchronized (lock(ctx.userId())) {
            String key = ctx.userId() + "\n" + idempotencyKey;
            Placed seen = placedByKey.get(key);
            if (seen != null) {
                if (!seen.previewId().equals(previewId)) {
                    throw new ApiException(
                            ErrorCode.IDEMPOTENCY_KEY_REUSED,
                            "This Idempotency-Key was already used for another order. Use a new key.");
                }
                return new Placement(venue.find(seen.orderId()).orElseThrow(), true);
            }

            StoredPreview stored = previews.get(previewId);
            if (stored == null || !stored.userId().equals(ctx.userId())) {
                throw new ApiException(ErrorCode.PREVIEW_NOT_FOUND, "No such preview. Preview the order first.");
            }
            if (stored.used()) {
                throw new ApiException(ErrorCode.PREVIEW_ALREADY_USED, "This preview was already placed.");
            }
            if (!clock.instant().isBefore(stored.preview().expiresAt())) {
                throw new ApiException(
                        ErrorCode.PREVIEW_EXPIRED, "The preview is more than 2 minutes old. Preview the order again.");
            }

            // Server-side validation again: the account or the market may have changed since.
            Evaluation now = evaluate(ctx.userId(), stored.preview().request());
            if (!now.errors().isEmpty()) {
                throw new ApiException(ErrorCode.VALIDATION_FAILED, "The order is no longer valid.", now.errors());
            }

            String inputDigest = Digests.of(previewId, stored.preview().request());
            List<String> refs = stored.blockId() == null ? List.of() : List.of(stored.blockId());
            verifier.requireAllowed(
                    new Verifier.Check("orders.place", ctx.requestId(), Digests.of(ctx.userId()), inputDigest, refs));

            Order order = venue.submit(ctx.userId(), stored.preview().request());
            previews.put(previewId, stored.markUsed());
            placedByKey.put(key, new Placed(previewId, order.id()));
            verifier.record(new Verifier.Block(
                    "orders.place",
                    ctx.requestId(),
                    Digests.of(ctx.userId()),
                    inputDigest,
                    Digests.of(order.id(), order.status(), order.filledQuantity(), order.total()),
                    refs));
            return new Placement(order, false);
        }
    }

    // --- read ------------------------------------------------------------------------------------

    public List<Order> orders(RequestContext ctx, OrderStatus status) {
        return venue.orders(ctx.userId()).stream()
                .filter(o -> status == null || o.status() == status)
                .toList();
    }

    public Order order(RequestContext ctx, String orderId) {
        Order o = venue.find(orderId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "No such order."));
        if (!o.userId().equals(ctx.userId())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "This order belongs to another user.");
        }
        return o;
    }

    public Portfolio portfolio(RequestContext ctx) {
        return venue.portfolio(ctx.userId());
    }

    public List<Instrument> instruments() {
        return instruments.all();
    }

    // --- cancel ----------------------------------------------------------------------------------

    public Order cancel(RequestContext ctx, String orderId) {
        synchronized (lock(ctx.userId())) {
            Order o = order(ctx, orderId);
            if (!OrderStatus.OPEN.contains(o.status())) {
                throw new ApiException(
                        ErrorCode.ORDER_NOT_CANCELLABLE,
                        "Only pending or partially filled orders can be cancelled; this one is "
                                + o.status().name().toLowerCase().replace('_', ' ') + ".");
            }
            String inputDigest = Digests.of(orderId);
            verifier.requireAllowed(new Verifier.Check(
                    "orders.cancel", ctx.requestId(), Digests.of(ctx.userId()), inputDigest, List.of()));
            Order cancelled = venue.cancel(ctx.userId(), orderId);
            verifier.record(new Verifier.Block(
                    "orders.cancel",
                    ctx.requestId(),
                    Digests.of(ctx.userId()),
                    inputDigest,
                    Digests.of(cancelled.id(), cancelled.status()),
                    List.of()));
            return cancelled;
        }
    }

    // --- validation and estimates ----------------------------------------------------------------

    private record Evaluation(
            OrderRequest request,
            Instrument instrument,
            BigDecimal price,
            BigDecimal amount,
            BigDecimal fees,
            BigDecimal total,
            BigDecimal resultingPosition,
            BigDecimal resultingBuyingPower,
            List<OrderError> errors,
            List<OrderWarning> warnings) {}

    private Evaluation evaluate(String userId, OrderRequest raw) {
        List<OrderError> errors = new ArrayList<>();
        List<OrderWarning> warnings = new ArrayList<>();
        OrderRequest r = raw == null ? new OrderRequest(null, null, null, null, null) : raw;
        String symbol = r.symbol() == null ? null : r.symbol().trim().toUpperCase();

        Instrument instrument = null;
        if (symbol == null || symbol.isEmpty()) {
            errors.add(new OrderError("REQUIRED", "symbol", "Choose an instrument."));
        } else {
            instrument = instruments.find(symbol).orElse(null);
            if (instrument == null) {
                errors.add(new OrderError("UNKNOWN_INSTRUMENT", "symbol", "There is no instrument '" + symbol + "'."));
            }
        }
        if (r.side() == null) errors.add(new OrderError("REQUIRED", "side", "Choose buy or sell."));
        if (r.type() == null) errors.add(new OrderError("REQUIRED", "type", "Choose market or limit."));

        BigDecimal qty = r.quantity();
        if (qty == null) {
            errors.add(new OrderError("REQUIRED", "quantity", "Enter a quantity."));
        } else if (qty.signum() <= 0) {
            errors.add(new OrderError("INVALID_QUANTITY", "quantity", "The quantity must be more than zero."));
        } else if (qty.stripTrailingZeros().scale() > 0) {
            errors.add(new OrderError("INVALID_QUANTITY", "quantity", "Only whole shares can be traded."));
        }

        if (r.type() == OrderType.LIMIT
                && (r.limitPrice() == null || r.limitPrice().signum() <= 0)) {
            errors.add(new OrderError("INVALID_LIMIT_PRICE", "limitPrice", "A limit order needs a price above zero."));
        }
        if (r.type() == OrderType.MARKET && r.limitPrice() != null) {
            errors.add(new OrderError("INVALID_LIMIT_PRICE", "limitPrice", "A market order has no limit price."));
        }

        boolean open = marketHours.isOpen(clock.instant());
        if (r.type() == OrderType.MARKET && !open) {
            errors.add(new OrderError(
                    "MARKET_CLOSED",
                    "type",
                    "The market is closed (open Monday to Friday, 9:30 to 16:00 New York time). Use a limit order."));
        }

        OrderRequest normalized = new OrderRequest(symbol, r.side(), r.type(), qty, r.limitPrice());
        if (!errors.isEmpty()) {
            return new Evaluation(normalized, instrument, null, null, null, null, null, null, errors, warnings);
        }

        BigDecimal reference = instrument.referencePrice();
        BigDecimal price = r.type() == OrderType.LIMIT ? r.limitPrice() : reference;
        BigDecimal amount = Fees.money(qty.multiply(price));
        BigDecimal fees = Fees.on(amount);
        Portfolio portfolio = venue.portfolio(userId);
        BigDecimal total;
        BigDecimal resultingPosition;
        BigDecimal resultingBuyingPower;

        if (r.side() == Side.BUY) {
            total = amount.add(fees);
            resultingPosition = portfolio.held(symbol).add(qty);
            resultingBuyingPower = portfolio.buyingPower().subtract(total);
            if (total.compareTo(portfolio.buyingPower()) > 0) {
                errors.add(new OrderError(
                        "INSUFFICIENT_FUNDS",
                        "quantity",
                        "This order needs " + total.toPlainString() + " " + instrument.currency()
                                + " but the buying power is "
                                + portfolio.buyingPower().toPlainString() + "."));
            } else if (total.compareTo(portfolio.buyingPower().multiply(LARGE_ORDER_SHARE)) > 0) {
                warnings.add(new OrderWarning("LARGE_ORDER", "This order uses more than half of your buying power."));
            }
        } else {
            total = amount.subtract(fees);
            resultingPosition = portfolio.held(symbol).subtract(qty);
            resultingBuyingPower = portfolio.buyingPower().add(total);
            BigDecimal sellable = portfolio.sellableQuantity(symbol);
            if (qty.compareTo(sellable) > 0) {
                errors.add(new OrderError(
                        "INSUFFICIENT_POSITION",
                        "quantity",
                        "You can sell at most " + sellable.toPlainString() + " " + symbol + "."));
            }
        }

        if (r.type() == OrderType.LIMIT) {
            BigDecimal distance = r.limitPrice().subtract(reference).abs().divide(reference, 4, RoundingMode.HALF_UP);
            if (distance.compareTo(FAR_LIMIT) > 0) {
                warnings.add(new OrderWarning(
                        "LIMIT_FAR_FROM_PRICE",
                        "The limit is more than 10% away from the reference price of " + reference.toPlainString()
                                + "."));
            }
            boolean marketable = r.side() == Side.BUY
                    ? reference.compareTo(r.limitPrice()) <= 0
                    : reference.compareTo(r.limitPrice()) >= 0;
            if (!marketable || !open) {
                warnings.add(new OrderWarning(
                        "WILL_NOT_FILL_NOW",
                        "The order will stay pending until the price reaches the limit and the market is open."));
            }
        }

        return new Evaluation(
                normalized,
                instrument,
                price,
                amount,
                fees,
                total,
                resultingPosition,
                Fees.money(resultingBuyingPower),
                errors,
                warnings);
    }

    private Object lock(String userId) {
        return userLocks.computeIfAbsent(userId, id -> new Object());
    }
}
