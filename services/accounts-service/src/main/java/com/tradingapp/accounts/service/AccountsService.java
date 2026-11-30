package com.tradingapp.accounts.service;

import com.tradingapp.accounts.api.ApiException;
import com.tradingapp.accounts.api.ErrorCode;
import com.tradingapp.accounts.context.RequestContext;
import com.tradingapp.accounts.domain.AccountCategory;
import com.tradingapp.accounts.domain.AccountId;
import com.tradingapp.accounts.domain.BankDataProvider;
import com.tradingapp.accounts.domain.Connection;
import com.tradingapp.accounts.domain.ConnectionRepository;
import com.tradingapp.accounts.domain.ConnectionStatus;
import com.tradingapp.accounts.domain.Direction;
import com.tradingapp.accounts.domain.ProviderAccount;
import com.tradingapp.accounts.domain.ProviderBalance;
import com.tradingapp.accounts.domain.ProviderErrorCode;
import com.tradingapp.accounts.domain.ProviderException;
import com.tradingapp.accounts.domain.ProviderTransaction;
import com.tradingapp.accounts.domain.TransactionCategory;
import com.tradingapp.accounts.domain.TransactionPage;
import com.tradingapp.accounts.domain.TransactionQuery;
import com.tradingapp.accounts.service.Views.AccountView;
import com.tradingapp.accounts.service.Views.AccountsView;
import com.tradingapp.accounts.service.Views.BalanceView;
import com.tradingapp.accounts.service.Views.BalancesView;
import com.tradingapp.accounts.service.Views.CategoryAmount;
import com.tradingapp.accounts.service.Views.ConnectionIssue;
import com.tradingapp.accounts.service.Views.ConnectionView;
import com.tradingapp.accounts.service.Views.ConnectionsView;
import com.tradingapp.accounts.service.Views.CustomerView;
import com.tradingapp.accounts.service.Views.SpendingView;
import com.tradingapp.accounts.service.Views.SummaryView;
import com.tradingapp.accounts.service.Views.TransactionView;
import com.tradingapp.accounts.service.Views.TransactionsView;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

/**
 * Accounts, balances and transactions for the calling user, across all their bank connections.
 * Talks to banks only through {@link BankDataProvider}; every request is scoped to {@link
 * RequestContext#userId()}.
 *
 * <p>List endpoints are partial by design: a bank that fails (for example an expired consent) is
 * reported in {@code unavailableConnections} and the other banks' data is still returned.
 */
@Service
public class AccountsService {

    /** Totals and spending are in this currency; accounts in other currencies are left out of them. */
    static final String REPORTING_CURRENCY = "USD";

    static final int MAX_LIMIT = 500;

    /** Categories that move money around rather than spend it. */
    private static final Set<TransactionCategory> NOT_SPENDING =
            EnumSet.of(TransactionCategory.TRANSFER, TransactionCategory.INVESTMENT, TransactionCategory.INCOME);

    private final BankDataProvider provider;
    private final ConnectionRepository connections;
    private final Clock clock;

    public AccountsService(BankDataProvider provider, ConnectionRepository connections, Clock clock) {
        this.provider = provider;
        this.connections = connections;
        this.clock = clock;
    }

    public CustomerView customer(RequestContext ctx) {
        ProviderException last = null;
        for (Connection c : connections.findByUserId(ctx.userId())) {
            if (c.status() != ConnectionStatus.ACTIVE) continue;
            try {
                return new CustomerView(call(c, () -> provider.customer(ctx, c)).name());
            } catch (ProviderException e) {
                last = e;
            }
        }
        if (last != null) throw last;
        throw new ApiException(ErrorCode.NOT_FOUND, "No linked bank to read the customer from.");
    }

    public ConnectionsView connections(RequestContext ctx) {
        return new ConnectionsView(connections.findByUserId(ctx.userId()).stream()
                .map(c -> new ConnectionView(c.id(), c.providerId(), c.providerName(), c.status()))
                .toList());
    }

    public AccountsView accounts(RequestContext ctx) {
        List<AccountView> out = new ArrayList<>();
        List<ConnectionIssue> issues = new ArrayList<>();
        for (Connection c : connections.findByUserId(ctx.userId())) {
            try {
                call(c, () -> provider.accounts(ctx, c)).forEach(a -> out.add(view(c, a)));
            } catch (ProviderException e) {
                issues.add(issue(c, e));
            }
        }
        return new AccountsView(out, issues);
    }

    public AccountView account(RequestContext ctx, String accountId) {
        Resolved r = resolve(ctx, accountId);
        return view(r.connection(), r.account());
    }

    public BalancesView balances(RequestContext ctx) {
        List<BalanceView> out = new ArrayList<>();
        List<ConnectionIssue> issues = new ArrayList<>();
        for (Connection c : connections.findByUserId(ctx.userId())) {
            try {
                out.addAll(balancesOf(ctx, c, call(c, () -> provider.accounts(ctx, c))));
            } catch (ProviderException e) {
                issues.add(issue(c, e));
            }
        }
        return new BalancesView(out, issues);
    }

    public BalanceView balance(RequestContext ctx, String accountId) {
        Resolved r = resolve(ctx, accountId);
        return balancesOf(ctx, r.connection(), List.of(r.account())).stream()
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "No balance for this account."));
    }

    public TransactionsView transactions(
            RequestContext ctx, String accountId, LocalDate from, LocalDate to, String cursor, Integer limit) {
        LocalDate today = LocalDate.now(clock);
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.minusDays(29);
        int size = limit != null ? limit : 100;
        if (start.isAfter(end)) throw new ApiException(ErrorCode.INVALID_REQUEST, "'from' must not be after 'to'.");
        if (size < 1 || size > MAX_LIMIT) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "'limit' must be between 1 and " + MAX_LIMIT + ".");
        }
        String pageToken = null;
        if (cursor != null) {
            TransactionCursor c = TransactionCursor.decode(cursor)
                    .filter(d -> d.accountId().equals(accountId) && d.from().equals(start) && d.to().equals(end))
                    .orElseThrow(() -> new ApiException(
                            ErrorCode.INVALID_REQUEST, "'cursor' is invalid or belongs to another query."));
            pageToken = c.pageToken();
        }

        Resolved r = resolve(ctx, accountId);
        TransactionQuery query = new TransactionQuery(start, end, pageToken, size);
        TransactionPage page = call(
                r.connection(),
                () -> provider.transactions(ctx, r.connection(), r.account().providerAccountId(), query));
        List<TransactionView> items =
                page.transactions().stream().map(t -> view(accountId, t)).toList();
        String next = page.nextPageToken() == null
                ? null
                : new TransactionCursor(accountId, start, end, page.nextPageToken()).encode();
        return new TransactionsView(items, next);
    }

    public SummaryView summary(RequestContext ctx) {
        LocalDate today = LocalDate.now(clock);
        BigDecimal cash = BigDecimal.ZERO;
        BigDecimal invested = BigDecimal.ZERO;
        BigDecimal owed = BigDecimal.ZERO;
        BigDecimal todayChange = BigDecimal.ZERO;
        Instant asOf = null;
        List<ConnectionIssue> issues = new ArrayList<>();

        for (Connection c : connections.findByUserId(ctx.userId())) {
            try {
                List<ProviderAccount> accounts = call(c, () -> provider.accounts(ctx, c)).stream()
                        .filter(a -> REPORTING_CURRENCY.equals(a.currency()))
                        .toList();
                List<String> ids = accounts.stream()
                        .map(ProviderAccount::providerAccountId)
                        .toList();
                List<ProviderBalance> balances = call(c, () -> provider.balances(ctx, c, ids));
                for (ProviderAccount a : accounts) {
                    ProviderBalance b = balances.stream()
                            .filter(x -> x.providerAccountId().equals(a.providerAccountId()))
                            .findFirst()
                            .orElse(null);
                    if (b == null) continue;
                    switch (a.category()) {
                        case DEPOSIT -> cash = cash.add(b.current());
                        case INVESTMENT -> invested = invested.add(b.current());
                        case LOAN, LINE_OF_CREDIT -> owed = owed.add(b.current());
                    }
                    if (asOf == null || b.asOf().isBefore(asOf)) asOf = b.asOf();
                    for (ProviderTransaction t : all(ctx, c, a, today, today)) {
                        todayChange = todayChange.add(signed(t));
                    }
                }
            } catch (ProviderException e) {
                issues.add(issue(c, e));
            }
        }
        BigDecimal total = cash.add(invested).subtract(owed);
        return new SummaryView(
                REPORTING_CURRENCY,
                total,
                cash,
                invested,
                owed,
                todayChange,
                asOf != null ? asOf : clock.instant(),
                issues);
    }

    public SpendingView spending(RequestContext ctx, YearMonth month) {
        YearMonth m = month != null ? month : YearMonth.now(clock);
        LocalDate today = LocalDate.now(clock);
        LocalDate from = m.atDay(1);
        LocalDate to = m.atEndOfMonth().isAfter(today) ? today : m.atEndOfMonth();
        Map<TransactionCategory, BigDecimal> byCategory = new EnumMap<>(TransactionCategory.class);
        List<ConnectionIssue> issues = new ArrayList<>();

        if (!from.isAfter(to)) {
            for (Connection c : connections.findByUserId(ctx.userId())) {
                try {
                    for (ProviderAccount a : call(c, () -> provider.accounts(ctx, c))) {
                        boolean spendable = a.category() == AccountCategory.DEPOSIT
                                || a.category() == AccountCategory.LINE_OF_CREDIT;
                        if (!spendable || !REPORTING_CURRENCY.equals(a.currency())) continue;
                        for (ProviderTransaction t : all(ctx, c, a, from, to)) {
                            if (t.direction() != Direction.DEBIT || NOT_SPENDING.contains(t.category())) continue;
                            TransactionCategory cat = t.category() != null ? t.category() : TransactionCategory.OTHER;
                            byCategory.merge(cat, t.amount(), BigDecimal::add);
                        }
                    }
                } catch (ProviderException e) {
                    issues.add(issue(c, e));
                }
            }
        }
        List<CategoryAmount> categories = byCategory.entrySet().stream()
                .map(e -> new CategoryAmount(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(CategoryAmount::amount).reversed())
                .toList();
        BigDecimal total = categories.stream().map(CategoryAmount::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new SpendingView(m.toString(), REPORTING_CURRENCY, total, categories, issues);
    }

    // --- helpers ---------------------------------------------------------------------------------

    private record Resolved(Connection connection, ProviderAccount account) {}

    /** Finds the account and checks it belongs to the caller: 404 if unknown, 403 if someone else's. */
    private Resolved resolve(RequestContext ctx, String accountId) {
        ApiException notFound = new ApiException(ErrorCode.NOT_FOUND, "No such account.");
        AccountId id = AccountId.decode(accountId).orElseThrow(() -> notFound);
        Connection c = connections.findById(id.connectionId()).orElseThrow(() -> notFound);
        if (!c.userId().equals(ctx.userId())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "This account belongs to another user.");
        }
        ProviderAccount account = call(c, () -> provider.accounts(ctx, c)).stream()
                .filter(a -> a.providerAccountId().equals(id.providerAccountId()))
                .findFirst()
                .orElseThrow(() -> notFound);
        return new Resolved(c, account);
    }

    /**
     * Calls the provider for one connection. A connection we already know has expired is not
     * called; a provider saying the consent expired marks the connection so.
     */
    private <T> T call(Connection c, Supplier<T> action) {
        ConnectionStatus known =
                connections.findById(c.id()).map(Connection::status).orElse(c.status());
        if (known == ConnectionStatus.CONSENT_EXPIRED) {
            throw new ProviderException(
                    ProviderErrorCode.CONSENT_EXPIRED, "Consent at " + c.providerName() + " expired; reconnect it.");
        }
        try {
            return action.get();
        } catch (ProviderException e) {
            if (e.code() == ProviderErrorCode.CONSENT_EXPIRED) {
                connections.updateStatus(c.id(), ConnectionStatus.CONSENT_EXPIRED);
            }
            throw e;
        }
    }

    private List<BalanceView> balancesOf(RequestContext ctx, Connection c, List<ProviderAccount> accounts) {
        List<String> ids =
                accounts.stream().map(ProviderAccount::providerAccountId).toList();
        return call(c, () -> provider.balances(ctx, c, ids)).stream()
                .map(b -> new BalanceView(
                        new AccountId(c.id(), b.providerAccountId()).encode(),
                        b.current(),
                        b.available(),
                        b.currency(),
                        b.asOf()))
                .toList();
    }

    /** Every transaction of an account in a window, following the provider's pages. */
    private List<ProviderTransaction> all(
            RequestContext ctx, Connection c, ProviderAccount a, LocalDate from, LocalDate to) {
        List<ProviderTransaction> out = new ArrayList<>();
        String token = null;
        do {
            TransactionQuery q = new TransactionQuery(from, to, token, MAX_LIMIT);
            TransactionPage page = call(c, () -> provider.transactions(ctx, c, a.providerAccountId(), q));
            out.addAll(page.transactions());
            token = page.nextPageToken();
        } while (token != null);
        return out;
    }

    private static BigDecimal signed(ProviderTransaction t) {
        return t.direction() == Direction.CREDIT ? t.amount() : t.amount().negate();
    }

    private static AccountView view(Connection c, ProviderAccount a) {
        return new AccountView(
                new AccountId(c.id(), a.providerAccountId()).encode(),
                c.id(),
                c.providerName(),
                a.displayName(),
                a.maskedNumber(),
                a.category(),
                a.type(),
                a.currency(),
                a.status());
    }

    private static TransactionView view(String accountId, ProviderTransaction t) {
        return new TransactionView(
                t.providerTransactionId(),
                accountId,
                t.transactionDate(),
                t.postedDate(),
                t.description(),
                t.amount(),
                t.direction(),
                signed(t),
                t.status(),
                t.category(),
                t.runningBalance());
    }

    private static ConnectionIssue issue(Connection c, ProviderException e) {
        return new ConnectionIssue(c.id(), c.providerName(), e.code().name(), e.getMessage());
    }
}
