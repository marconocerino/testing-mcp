package com.tradingapp.orders.domain;

import java.util.List;
import java.util.Optional;

/** The port to instruments and their prices: a fixed list now, market data later. */
public interface InstrumentCatalog {

    List<Instrument> all();

    Optional<Instrument> find(String symbol);
}
