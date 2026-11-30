package com.tradingapp.orders.domain;

import java.math.BigDecimal;

/** What the user asks for: validated by the service, then sent to the venue. */
public record OrderRequest(String symbol, Side side, OrderType type, BigDecimal quantity, BigDecimal limitPrice) {}
