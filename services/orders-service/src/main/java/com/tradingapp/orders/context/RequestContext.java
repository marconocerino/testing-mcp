package com.tradingapp.orders.context;

/**
 * Who is asking. MVP: authentication is deferred (docs/decisions.md), so {@code userId} comes from
 * the {@code X-User-Id} header; with SSO it comes from the verified token instead.
 */
public record RequestContext(String userId, String requestId) {}
