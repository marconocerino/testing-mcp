package com.tradingapp.accounts.domain;

import java.util.List;

/** Transactions newest first; {@code nextPageToken} is null on the last page. */
public record TransactionPage(List<ProviderTransaction> transactions, String nextPageToken) {}
