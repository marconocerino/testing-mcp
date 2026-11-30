package com.tradingapp.accounts.service;

import com.tradingapp.accounts.domain.AccountCategory;
import com.tradingapp.accounts.domain.AccountStatus;
import com.tradingapp.accounts.domain.AccountType;
import com.tradingapp.accounts.domain.ConnectionStatus;
import com.tradingapp.accounts.domain.Direction;
import com.tradingapp.accounts.domain.TransactionCategory;
import com.tradingapp.accounts.domain.TransactionStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The service's normalized schema: what the API returns (docs: {@code static/openapi.yaml}). No
 * provider ids or formats; independent of any bank or aggregator.
 */
public final class Views {

    private Views() {}

    public record CustomerView(String name) {}

    public record ConnectionView(String id, String providerId, String providerName, ConnectionStatus status) {}

    public record ConnectionsView(List<ConnectionView> connections) {}

    /** A bank the data could not be read from; the rest of the response still holds. */
    public record ConnectionIssue(String connectionId, String providerName, String code, String message) {}

    public record AccountView(
            String id,
            String connectionId,
            String providerName,
            String displayName,
            String maskedNumber,
            AccountCategory category,
            AccountType type,
            String currency,
            AccountStatus status) {}

    public record AccountsView(List<AccountView> accounts, List<ConnectionIssue> unavailableConnections) {}

    public record BalanceView(
            String accountId, BigDecimal current, BigDecimal available, String currency, Instant asOf) {}

    public record BalancesView(List<BalanceView> balances, List<ConnectionIssue> unavailableConnections) {}

    /**
     * @param signedAmount {@code amount} with a sign: positive for money in, negative for money out
     */
    public record TransactionView(
            String id,
            String accountId,
            LocalDate transactionDate,
            LocalDate postedDate,
            String description,
            BigDecimal amount,
            Direction direction,
            BigDecimal signedAmount,
            TransactionStatus status,
            TransactionCategory category,
            BigDecimal runningBalance) {}

    /** @param nextCursor pass it back as {@code cursor} for the next page; absent on the last page */
    public record TransactionsView(List<TransactionView> transactions, String nextCursor) {}

    /**
     * Totals over the user's accounts in {@code currency}.
     *
     * @param totalBalance cash plus invested, minus what is owed
     * @param todayChange net money in and out today, pending included
     * @param asOf the oldest balance's as-of time
     */
    public record SummaryView(
            String currency,
            BigDecimal totalBalance,
            BigDecimal cash,
            BigDecimal invested,
            BigDecimal owed,
            BigDecimal todayChange,
            Instant asOf,
            List<ConnectionIssue> unavailableConnections) {}

    public record CategoryAmount(TransactionCategory category, BigDecimal amount) {}

    /** Money out in a calendar month by category, largest first. Transfers and investments are left out. */
    public record SpendingView(
            String month,
            String currency,
            BigDecimal total,
            List<CategoryAmount> categories,
            List<ConnectionIssue> unavailableConnections) {}
}
