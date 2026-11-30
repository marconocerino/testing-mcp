package com.tradingapp.accounts.context;

/**
 * Who is asking, and how. Passed to every provider call.
 *
 * <p>MVP: authentication is deferred (docs/decisions.md), so {@code userId} comes from the {@code
 * X-User-Id} header. When SSO arrives it comes from the verified token instead; nothing else changes.
 */
public record RequestContext(String userId, InteractionType interactionType, String requestId) {}
