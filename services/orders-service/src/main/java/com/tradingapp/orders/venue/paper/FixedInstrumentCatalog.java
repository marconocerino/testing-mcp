package com.tradingapp.orders.venue.paper;

import com.tradingapp.orders.domain.Instrument;
import com.tradingapp.orders.domain.InstrumentCatalog;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** The fixed list of mock instruments (invented names and prices; CLAUDE.md rule 6). */
@Component
public class FixedInstrumentCatalog implements InstrumentCatalog {

    static final List<Instrument> INSTRUMENTS = List.of(
            new Instrument("ALPN", "Alpine Robotics", "USD", new BigDecimal("128.55")),
            new Instrument("VELO", "Velo Mobility", "USD", new BigDecimal("54.15")),
            new Instrument("NRTH", "Northwind Energy", "USD", new BigDecimal("31.80")),
            new Instrument("MERI", "Meridian Health", "USD", new BigDecimal("47.65")),
            new Instrument("CRSL", "Carousel Media", "USD", new BigDecimal("72.02")));

    @Override
    public List<Instrument> all() {
        return INSTRUMENTS;
    }

    @Override
    public Optional<Instrument> find(String symbol) {
        return INSTRUMENTS.stream().filter(i -> i.symbol().equals(symbol)).findFirst();
    }
}
