package com.tradingapp.accounts.domain;

import java.time.LocalDate;

/**
 * One page of transactions in a date window (inclusive). {@code pageToken} is null for the first
 * page, otherwise the provider's own token from the previous page (Akoya: its {@code links.next}).
 */
public record TransactionQuery(LocalDate from, LocalDate to, String pageToken, int limit) {}
