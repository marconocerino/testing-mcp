package com.tradingapp.orders.domain;

/** Something the user should know before confirming; it doesn't block the order. */
public record OrderWarning(String code, String message) {}
