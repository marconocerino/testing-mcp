package com.tradingapp.accounts.provider.mock;

import static org.assertj.core.api.Assertions.assertThat;

import com.tradingapp.accounts.domain.ProviderTransaction;
import com.tradingapp.accounts.domain.TransactionStatus;
import com.tradingapp.accounts.provider.mock.MockBankData.SeedAccount;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** E2-S1: at least 3 users with 2-5 accounts each and 90 days of transactions. */
class MockBankDataTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 27);

    @Test
    void hasAtLeastThreeUsersWithTwoToFiveAccountsEach() {
        assertThat(MockBankData.USERS).hasSizeGreaterThanOrEqualTo(3);
        Map<String, String> connectionOwner = MockBankData.CONNECTIONS.stream()
                .collect(Collectors.toMap(
                        MockBankData.SeedConnection::connectionId, MockBankData.SeedConnection::userId));
        Map<String, Long> perUser = MockBankData.ACCOUNTS.stream()
                .collect(Collectors.groupingBy(a -> connectionOwner.get(a.connectionId()), Collectors.counting()));
        for (MockBankData.SeedUser user : MockBankData.USERS) {
            assertThat(perUser.get(user.userId())).as(user.userId()).isBetween(2L, 5L);
        }
    }

    @Test
    void everyAccountHasNinetyDaysOfTransactions() {
        for (SeedAccount account : MockBankData.ACCOUNTS) {
            List<ProviderTransaction> all = MockBankData.transactions(account, TODAY);
            assertThat(all).as(account.name()).isNotEmpty();
            assertThat(all.getLast().transactionDate()).isAfterOrEqualTo(TODAY.minusDays(89));
            assertThat(all.getFirst().transactionDate()).isBeforeOrEqualTo(TODAY);
            assertThat(all).allSatisfy(t -> assertThat(t.transactionDate()).isAfterOrEqualTo(TODAY.minusDays(89)));
        }
        // The busiest pattern covers the whole window, first and last month included.
        List<ProviderTransaction> everyday = MockBankData.transactions(MockBankData.ACCOUNTS.getFirst(), TODAY);
        assertThat(everyday.getLast().transactionDate()).isBefore(TODAY.minusDays(80));
    }

    @Test
    void isDeterministicPerDay() {
        SeedAccount account = MockBankData.ACCOUNTS.getFirst();
        assertThat(MockBankData.transactions(account, TODAY)).isEqualTo(MockBankData.transactions(account, TODAY));
        // A new day adds today's transactions without changing older ones' content.
        List<String> yesterdayView = MockBankData.transactions(account, TODAY.minusDays(1)).stream()
                .filter(t -> t.transactionDate().isBefore(TODAY.minusDays(3)))
                .map(t -> t.description() + t.amount() + t.transactionDate())
                .toList();
        List<String> todayView = MockBankData.transactions(account, TODAY).stream()
                .filter(t -> t.transactionDate().isBefore(TODAY.minusDays(3))
                        && !t.transactionDate().isBefore(TODAY.minusDays(89)))
                .map(t -> t.description() + t.amount() + t.transactionDate())
                .toList();
        assertThat(yesterdayView).containsAll(todayView);
    }

    @Test
    void runningBalancesEndAtTheCurrentBalance() {
        for (SeedAccount account : MockBankData.ACCOUNTS) {
            List<ProviderTransaction> posted = MockBankData.transactions(account, TODAY).stream()
                    .filter(t -> t.status() == TransactionStatus.POSTED)
                    .toList();
            if (posted.isEmpty()) continue;
            assertThat(posted.getFirst().runningBalance()).isEqualByComparingTo(account.balance());
            for (int i = 1; i < posted.size(); i++) {
                ProviderTransaction newer = posted.get(i - 1);
                BigDecimal before = newer.runningBalance()
                        .subtract(MockBankData.effect(
                                account,
                                new MockBankData.Draft(
                                        newer.transactionDate(),
                                        newer.description(),
                                        newer.amount(),
                                        newer.direction(),
                                        newer.category())));
                assertThat(posted.get(i).runningBalance()).isEqualByComparingTo(before);
            }
        }
    }

    @Test
    void theLastTwoDaysArePending() {
        List<ProviderTransaction> all = MockBankData.transactions(MockBankData.ACCOUNTS.getFirst(), TODAY);
        assertThat(all)
                .allSatisfy(t -> assertThat(t.status())
                        .isEqualTo(
                                t.transactionDate().isBefore(TODAY.minusDays(1))
                                        ? TransactionStatus.POSTED
                                        : TransactionStatus.PENDING));
    }
}
