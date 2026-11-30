package com.tradingapp.accounts.domain;

/** An account as the provider describes it, already mapped to our normalized fields. */
public record ProviderAccount(
        String providerAccountId,
        String displayName,
        String maskedNumber,
        AccountCategory category,
        AccountType type,
        String currency,
        AccountStatus status) {}
