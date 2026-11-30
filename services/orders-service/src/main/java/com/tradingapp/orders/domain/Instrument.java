package com.tradingapp.orders.domain;

import java.math.BigDecimal;

/**
 * A tradable instrument with a reference price for validation and estimates. There is no market
 * data service: the price is fixed mock data (E2-S2).
 */
public record Instrument(String symbol, String name, String currency, BigDecimal referencePrice) {}
