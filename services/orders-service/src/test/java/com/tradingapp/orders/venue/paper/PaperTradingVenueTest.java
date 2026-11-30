package com.tradingapp.orders.venue.paper;

import static org.assertj.core.api.Assertions.assertThat;

import com.tradingapp.orders.domain.Order;
import com.tradingapp.orders.domain.OrderRequest;
import com.tradingapp.orders.domain.OrderStatus;
import com.tradingapp.orders.domain.OrderType;
import com.tradingapp.orders.domain.Side;
import com.tradingapp.orders.support.TestSupport;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PaperTradingVenueTest {

    private final PaperTradingVenue venue = new PaperTradingVenue(
            new FixedInstrumentCatalog(),
            new MarketHours(),
            Clock.fixed(TestSupport.MARKET_OPEN, ZoneOffset.UTC),
            new BigDecimal("1000000.00"));

    @Test
    void largeMarketOrdersFillPartially() {
        Order o =
                venue.submit("big", new OrderRequest("NRTH", Side.BUY, OrderType.MARKET, new BigDecimal("1500"), null));
        assertThat(o.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(o.filledQuantity()).isEqualByComparingTo("1000");
        assertThat(venue.portfolio("big").held("NRTH")).isEqualByComparingTo("1000");
    }

    @Test
    void openSellsReserveShares() {
        venue.submit("s", new OrderRequest("MERI", Side.BUY, OrderType.MARKET, new BigDecimal("10"), null));
        Order sell = venue.submit(
                "s",
                new OrderRequest("MERI", Side.SELL, OrderType.LIMIT, new BigDecimal("4"), new BigDecimal("99.00")));
        assertThat(sell.status()).isEqualTo(OrderStatus.PENDING);
        assertThat(venue.portfolio("s").sellableQuantity("MERI")).isEqualByComparingTo("6");
        venue.cancel("s", sell.id());
        assertThat(venue.portfolio("s").sellableQuantity("MERI")).isEqualByComparingTo("10");
    }

    @Test
    void seedHasEveryStatusForTheDemoUser() {
        assertThat(venue.orders("user-1")).extracting(Order::status).contains(OrderStatus.values());
    }
}
