package com.tradingapp.orders.api;

import com.tradingapp.orders.domain.Instrument;
import com.tradingapp.orders.domain.Order;
import com.tradingapp.orders.domain.OrderStatus;
import com.tradingapp.orders.domain.OrderType;
import com.tradingapp.orders.domain.OrderWarning;
import com.tradingapp.orders.domain.Portfolio;
import com.tradingapp.orders.domain.Position;
import com.tradingapp.orders.domain.Side;
import com.tradingapp.orders.service.OrderService.Preview;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Request and response bodies (contract: {@code static/openapi.yaml}). */
public final class Dtos {

    private Dtos() {}

    public record PreviewRequest(
            String symbol, Side side, OrderType type, BigDecimal quantity, BigDecimal limitPrice) {}

    public record PlaceRequest(String previewId) {}

    public record PreviewView(
            String previewId,
            Instant expiresAt,
            String symbol,
            String instrumentName,
            Side side,
            OrderType type,
            BigDecimal quantity,
            BigDecimal limitPrice,
            String currency,
            BigDecimal estimatedPrice,
            BigDecimal estimatedAmount,
            BigDecimal estimatedFees,
            BigDecimal estimatedTotal,
            BigDecimal resultingPosition,
            BigDecimal resultingBuyingPower,
            List<OrderWarning> warnings) {

        static PreviewView of(Preview p) {
            return new PreviewView(
                    p.previewId(),
                    p.expiresAt(),
                    p.request().symbol(),
                    p.instrumentName(),
                    p.request().side(),
                    p.request().type(),
                    p.request().quantity(),
                    p.request().limitPrice(),
                    p.currency(),
                    p.estimatedPrice(),
                    p.estimatedAmount(),
                    p.estimatedFees(),
                    p.estimatedTotal(),
                    p.resultingPosition(),
                    p.resultingBuyingPower(),
                    p.warnings());
        }
    }

    public record OrderView(
            String id,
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

        static OrderView of(Order o) {
            return new OrderView(
                    o.id(),
                    o.symbol(),
                    o.side(),
                    o.type(),
                    o.quantity(),
                    o.limitPrice(),
                    o.status(),
                    o.filledQuantity(),
                    o.averageFillPrice(),
                    o.fees(),
                    o.total(),
                    o.currency(),
                    o.createdAt(),
                    o.updatedAt());
        }
    }

    public record OrdersView(List<OrderView> orders) {}

    public record InstrumentsView(List<Instrument> instruments) {}

    public record PositionView(
            String symbol,
            BigDecimal quantity,
            BigDecimal sellableQuantity,
            BigDecimal averageCost,
            BigDecimal referencePrice) {}

    public record PortfolioView(
            String currency, BigDecimal cash, BigDecimal buyingPower, List<PositionView> positions) {

        static PortfolioView of(Portfolio p, List<Instrument> instruments) {
            Map<String, BigDecimal> prices =
                    instruments.stream().collect(Collectors.toMap(Instrument::symbol, Instrument::referencePrice));
            Map<String, Position> sellable =
                    p.sellable().stream().collect(Collectors.toMap(Position::symbol, Function.identity()));
            return new PortfolioView(
                    p.currency(),
                    p.cash(),
                    p.buyingPower(),
                    p.positions().stream()
                            .map(pos -> new PositionView(
                                    pos.symbol(),
                                    pos.quantity(),
                                    sellable.containsKey(pos.symbol())
                                            ? sellable.get(pos.symbol()).quantity()
                                            : pos.quantity(),
                                    pos.averageCost(),
                                    prices.get(pos.symbol())))
                            .toList());
        }
    }
}
