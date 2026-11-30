package com.tradingapp.orders.domain;

/** MARKET fills at the market price and needs the market open; LIMIT fills at its price or better. */
public enum OrderType {
    MARKET,
    LIMIT
}
