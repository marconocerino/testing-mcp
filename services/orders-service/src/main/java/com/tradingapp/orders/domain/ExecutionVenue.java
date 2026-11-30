package com.tradingapp.orders.domain;

import java.util.List;
import java.util.Optional;

/**
 * The port to where orders execute: the paper-trading engine in v1 (no real broker or exchange,
 * E2-S2); a broker adapter could implement it later. Validation, previews, idempotency, limits and
 * the verifier stay in the service, so they hold whichever venue is used.
 */
public interface ExecutionVenue {

    Portfolio portfolio(String userId);

    /** Submits an already validated order; the venue decides how much fills. */
    Order submit(String userId, OrderRequest request);

    /** Cancels what has not filled yet. The caller has checked ownership and that the order is open. */
    Order cancel(String userId, String orderId);

    /** The user's orders, newest first. */
    List<Order> orders(String userId);

    Optional<Order> find(String orderId);
}
