package com.tradingapp.orders.domain;

/** One validation problem, tied to the request field it is about (for the order ticket, E4-S4). */
public record OrderError(String code, String field, String message) {}
