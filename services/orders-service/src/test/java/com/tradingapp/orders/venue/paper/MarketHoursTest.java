package com.tradingapp.orders.venue.paper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class MarketHoursTest {

    private final MarketHours hours = new MarketHours();

    @Test
    void openOnWeekdaysFromNineThirtyToFourNewYorkTime() {
        assertThat(hours.isOpen(Instant.parse("2026-11-27T14:30:00Z"))).isTrue(); // 09:30 EST
        assertThat(hours.isOpen(Instant.parse("2026-11-27T14:29:59Z"))).isFalse();
        assertThat(hours.isOpen(Instant.parse("2026-11-27T20:59:59Z"))).isTrue();
        assertThat(hours.isOpen(Instant.parse("2026-11-27T21:00:00Z"))).isFalse(); // 16:00 EST
        assertThat(hours.isOpen(Instant.parse("2026-07-01T13:30:00Z"))).isTrue(); // 09:30 EDT
    }

    @Test
    void closedAtWeekends() {
        assertThat(hours.isOpen(Instant.parse("2026-11-28T16:00:00Z"))).isFalse();
        assertThat(hours.isOpen(Instant.parse("2026-11-29T16:00:00Z"))).isFalse();
    }
}
