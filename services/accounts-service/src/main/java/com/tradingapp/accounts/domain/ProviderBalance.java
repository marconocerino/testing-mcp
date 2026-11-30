package com.tradingapp.accounts.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A balance from the provider.
 *
 * @param current posted balance; for loans and lines of credit, the amount owed
 * @param available what can be spent now (current minus pending debits, or the credit left), when
 *     the provider knows it; null for investment accounts
 * @param asOf when the provider last refreshed it (provider data can be stale)
 */
public record ProviderBalance(
        String providerAccountId, BigDecimal current, BigDecimal available, String currency, Instant asOf) {}
