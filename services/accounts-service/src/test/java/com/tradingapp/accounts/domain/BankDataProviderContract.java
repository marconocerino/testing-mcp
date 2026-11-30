package com.tradingapp.accounts.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tradingapp.accounts.context.InteractionType;
import com.tradingapp.accounts.context.RequestContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Behaviour every {@link BankDataProvider} must have. The mock passes it now; a future Akoya
 * adapter runs the same tests (against recorded responses) before anyone switches to it.
 */
public abstract class BankDataProviderContract {

    protected abstract BankDataProvider provider();

    /** A connection with consent, holding at least one account with transactions in the last 30 days. */
    protected abstract Connection activeConnection();

    /** A connection whose consent expired at the bank. */
    protected abstract Connection expiredConnection();

    protected abstract LocalDate today();

    protected RequestContext ctx() {
        return new RequestContext(activeConnection().userId(), InteractionType.USER, "contract-test");
    }

    private List<ProviderAccount> accounts() {
        return provider().accounts(ctx(), activeConnection());
    }

    @Test
    void accountsAreNormalized() {
        List<ProviderAccount> accounts = accounts();
        assertThat(accounts).isNotEmpty();
        assertThat(accounts).extracting(ProviderAccount::providerAccountId).doesNotHaveDuplicates();
        for (ProviderAccount a : accounts) {
            assertThat(a.displayName()).isNotBlank();
            assertThat(a.category()).isNotNull();
            assertThat(a.type()).isNotNull();
            assertThat(a.currency()).matches("[A-Z]{3}");
        }
    }

    @Test
    void balancesComeBackOnlyForTheAccountsAsked() {
        List<ProviderAccount> accounts = accounts();
        String first = accounts.getFirst().providerAccountId();
        List<ProviderBalance> one = provider().balances(ctx(), activeConnection(), List.of(first));
        assertThat(one).extracting(ProviderBalance::providerAccountId).containsExactly(first);

        List<String> all =
                accounts.stream().map(ProviderAccount::providerAccountId).toList();
        List<ProviderBalance> balances = provider().balances(ctx(), activeConnection(), all);
        assertThat(balances).extracting(ProviderBalance::providerAccountId).containsExactlyInAnyOrderElementsOf(all);
        for (ProviderBalance b : balances) {
            assertThat(b.current()).isNotNull();
            assertThat(b.currency()).matches("[A-Z]{3}");
            assertThat(b.asOf()).isNotNull();
        }
    }

    @Test
    void transactionsStayInTheWindowNewestFirst() {
        LocalDate from = today().minusDays(29);
        for (ProviderAccount a : accounts()) {
            List<ProviderTransaction> all = page(a, from, today(), 500);
            assertThat(all).allSatisfy(t -> assertThat(t.transactionDate()).isBetween(from, today()));
            for (int i = 1; i < all.size(); i++) {
                assertThat(all.get(i).transactionDate())
                        .isBeforeOrEqualTo(all.get(i - 1).transactionDate());
            }
            for (ProviderTransaction t : all) {
                assertThat(t.amount()).isGreaterThan(BigDecimal.ZERO);
                assertThat(t.direction()).isNotNull();
                if (t.status() == TransactionStatus.PENDING)
                    assertThat(t.postedDate()).isNull();
                else assertThat(t.postedDate()).isNotNull();
            }
        }
    }

    @Test
    void pagesCoverEveryTransactionOnceWithoutGaps() {
        ProviderAccount a = accounts().getFirst();
        LocalDate from = today().minusDays(29);
        List<ProviderTransaction> whole = page(a, from, today(), 500);
        assertThat(whole).isNotEmpty();

        List<ProviderTransaction> paged = new ArrayList<>();
        String token = null;
        int pages = 0;
        do {
            TransactionPage p = provider()
                    .transactions(
                            ctx(),
                            activeConnection(),
                            a.providerAccountId(),
                            new TransactionQuery(from, today(), token, 3));
            assertThat(p.transactions().size()).isLessThanOrEqualTo(3);
            paged.addAll(p.transactions());
            token = p.nextPageToken();
            assertThat(++pages).isLessThan(1000);
        } while (token != null);

        assertThat(paged).containsExactlyElementsOf(whole);
        assertThat(new HashSet<>(paged.stream()
                        .map(ProviderTransaction::providerTransactionId)
                        .toList()))
                .hasSize(paged.size());
    }

    @Test
    void anExpiredConsentIsReportedAsSuch() {
        RequestContext ctx = new RequestContext(expiredConnection().userId(), InteractionType.USER, "contract-test");
        assertThatThrownBy(() -> provider().accounts(ctx, expiredConnection()))
                .isInstanceOfSatisfying(
                        ProviderException.class,
                        e -> assertThat(e.code()).isEqualTo(ProviderErrorCode.CONSENT_EXPIRED));
    }

    @Test
    void anUnknownAccountIsReportedAsSuch() {
        assertThatThrownBy(() -> provider()
                        .transactions(
                                ctx(),
                                activeConnection(),
                                "no-such-account",
                                new TransactionQuery(today().minusDays(1), today(), null, 10)))
                .isInstanceOfSatisfying(
                        ProviderException.class,
                        e -> assertThat(e.code()).isEqualTo(ProviderErrorCode.ACCOUNT_NOT_FOUND));
    }

    @Test
    void customerHasAName() {
        assertThat(provider().customer(ctx(), activeConnection()).name()).isNotBlank();
    }

    private List<ProviderTransaction> page(ProviderAccount a, LocalDate from, LocalDate to, int limit) {
        List<ProviderTransaction> out = new ArrayList<>();
        String token = null;
        do {
            TransactionPage p = provider()
                    .transactions(
                            ctx(),
                            activeConnection(),
                            a.providerAccountId(),
                            new TransactionQuery(from, to, token, limit));
            out.addAll(p.transactions());
            token = p.nextPageToken();
        } while (token != null);
        return out;
    }
}
