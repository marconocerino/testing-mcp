package com.tradingapp.accounts.provider.mock;

import com.tradingapp.accounts.context.RequestContext;
import com.tradingapp.accounts.domain.AccountCategory;
import com.tradingapp.accounts.domain.BankDataProvider;
import com.tradingapp.accounts.domain.Connection;
import com.tradingapp.accounts.domain.Customer;
import com.tradingapp.accounts.domain.Direction;
import com.tradingapp.accounts.domain.ProviderAccount;
import com.tradingapp.accounts.domain.ProviderBalance;
import com.tradingapp.accounts.domain.ProviderErrorCode;
import com.tradingapp.accounts.domain.ProviderException;
import com.tradingapp.accounts.domain.ProviderTransaction;
import com.tradingapp.accounts.domain.TransactionPage;
import com.tradingapp.accounts.domain.TransactionQuery;
import com.tradingapp.accounts.domain.TransactionStatus;
import com.tradingapp.accounts.provider.mock.MockBankData.SeedAccount;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * The v1 provider: serves {@link MockBankData} the way a real provider would, including paging by
 * an opaque token and refusing connections whose consent expired. Selected with {@code
 * accounts.provider=mock} (the default).
 */
@Component
@ConditionalOnProperty(name = "accounts.provider", havingValue = "mock", matchIfMissing = true)
public class MockBankDataProvider implements BankDataProvider {

    private final Clock clock;

    public MockBankDataProvider(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Customer customer(RequestContext context, Connection connection) {
        checkConsent(connection);
        return MockBankData.USERS.stream()
                .filter(u -> u.userId().equals(connection.userId()))
                .findFirst()
                .map(u -> new Customer(u.name()))
                .orElseThrow(() -> new ProviderException(ProviderErrorCode.PROVIDER_UNAVAILABLE, "Unknown customer."));
    }

    @Override
    public List<ProviderAccount> accounts(RequestContext context, Connection connection) {
        checkConsent(connection);
        return seedAccounts(connection).stream()
                .map(SeedAccount::toProviderAccount)
                .toList();
    }

    @Override
    public List<ProviderBalance> balances(
            RequestContext context, Connection connection, List<String> providerAccountIds) {
        checkConsent(connection);
        Instant asOf = clock.instant().truncatedTo(ChronoUnit.MINUTES);
        return seedAccounts(connection).stream()
                .filter(a -> providerAccountIds.contains(a.providerAccountId()))
                .map(a -> new ProviderBalance(
                        a.providerAccountId(), a.balance(), available(a), MockBankData.CURRENCY, asOf))
                .toList();
    }

    @Override
    public TransactionPage transactions(
            RequestContext context, Connection connection, String providerAccountId, TransactionQuery query) {
        checkConsent(connection);
        SeedAccount account = find(connection, providerAccountId);
        List<ProviderTransaction> inWindow = MockBankData.transactions(account, today()).stream()
                .filter(t -> !t.transactionDate().isBefore(query.from())
                        && !t.transactionDate().isAfter(query.to()))
                .toList();
        int offset = offset(query.pageToken());
        int end = Math.min(offset + query.limit(), inWindow.size());
        List<ProviderTransaction> page = offset >= inWindow.size() ? List.of() : inWindow.subList(offset, end);
        return new TransactionPage(page, end < inWindow.size() ? String.valueOf(end) : null);
    }

    private BigDecimal available(SeedAccount account) {
        if (account.category() == AccountCategory.INVESTMENT) return null;
        if (account.liability()) return MockBankData.CREDIT_LIMIT.subtract(account.balance());
        BigDecimal pendingDebits = MockBankData.transactions(account, today()).stream()
                .filter(t -> t.status() == TransactionStatus.PENDING && t.direction() == Direction.DEBIT)
                .map(ProviderTransaction::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return account.balance().subtract(pendingDebits);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static void checkConsent(Connection connection) {
        boolean expired = MockBankData.CONNECTIONS.stream()
                .anyMatch(c -> c.connectionId().equals(connection.id()) && c.consentExpired());
        if (expired) {
            throw new ProviderException(
                    ProviderErrorCode.CONSENT_EXPIRED,
                    "Consent at " + connection.providerName() + " expired; the user must reconnect.");
        }
    }

    private static List<SeedAccount> seedAccounts(Connection connection) {
        return MockBankData.ACCOUNTS.stream()
                .filter(a -> a.connectionId().equals(connection.id()))
                .toList();
    }

    private static SeedAccount find(Connection connection, String providerAccountId) {
        return seedAccounts(connection).stream()
                .filter(a -> a.providerAccountId().equals(providerAccountId))
                .findFirst()
                .orElseThrow(() -> new ProviderException(ProviderErrorCode.ACCOUNT_NOT_FOUND, "Unknown account."));
    }

    private static int offset(String pageToken) {
        if (pageToken == null) return 0;
        try {
            return Math.max(0, Integer.parseInt(pageToken));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
