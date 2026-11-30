package com.tradingapp.orders.domain;

import java.math.BigDecimal;

public record Position(String symbol, BigDecimal quantity, BigDecimal averageCost) {}
