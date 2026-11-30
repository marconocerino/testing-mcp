package com.tradingapp.accounts.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A transaction from the provider.
 *
 * @param amount always positive; {@code direction} says whether money came in or went out
 * @param postedDate null while pending
 * @param runningBalance balance after this transaction, when the provider sends it; null for
 *     pending transactions
 */
public record ProviderTransaction(
        String providerTransactionId,
        LocalDate transactionDate,
        LocalDate postedDate,
        String description,
        BigDecimal amount,
        Direction direction,
        TransactionStatus status,
        TransactionCategory category,
        BigDecimal runningBalance) {}
