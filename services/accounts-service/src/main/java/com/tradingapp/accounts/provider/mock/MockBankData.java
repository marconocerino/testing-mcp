package com.tradingapp.accounts.provider.mock;

import com.tradingapp.accounts.domain.AccountCategory;
import com.tradingapp.accounts.domain.AccountStatus;
import com.tradingapp.accounts.domain.AccountType;
import com.tradingapp.accounts.domain.Direction;
import com.tradingapp.accounts.domain.ProviderAccount;
import com.tradingapp.accounts.domain.ProviderTransaction;
import com.tradingapp.accounts.domain.TransactionCategory;
import com.tradingapp.accounts.domain.TransactionStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/**
 * Seed data for the mock provider: 3 users, 2 to 5 accounts each, spread over several mock banks,
 * with 90 days of transactions up to today. All invented (CLAUDE.md rule 6).
 *
 * <p>Deterministic: a day's transactions depend only on the account and the date, so the same day
 * always shows the same data and tests can fix the clock. The last two days are pending.
 */
public final class MockBankData {

    /** Days of transaction history, today included. */
    public static final int HISTORY_DAYS = 90;

    static final String CURRENCY = "USD";

    record SeedUser(String userId, String name) {}

    record SeedConnection(
            String connectionId, String userId, String providerId, String providerName, boolean consentExpired) {}

    /** How an account's transactions are generated. */
    enum Pattern {
        EVERYDAY,
        SAVINGS,
        TRADING_CASH,
        PORTFOLIO,
        CREDIT_CARD
    }

    record SeedAccount(
            String connectionId,
            String providerAccountId,
            String name,
            String mask,
            AccountCategory category,
            AccountType type,
            BigDecimal balance,
            Pattern pattern) {

        ProviderAccount toProviderAccount() {
            return new ProviderAccount(
                    providerAccountId, name, "••" + mask, category, type, CURRENCY, AccountStatus.OPEN);
        }

        boolean liability() {
            return category == AccountCategory.LOAN || category == AccountCategory.LINE_OF_CREDIT;
        }
    }

    static final List<SeedUser> USERS = List.of(
            new SeedUser("user-1", "Jordan Doe"),
            new SeedUser("user-2", "Alex Rivera"),
            new SeedUser("user-3", "Sam Lee"));

    static final List<SeedConnection> CONNECTIONS = List.of(
            new SeedConnection("conn-1", "user-1", "mock-national", "Mock National Bank", false),
            new SeedConnection("conn-2", "user-1", "mock-brokerage", "Mock Brokerage", false),
            new SeedConnection("conn-3", "user-2", "mock-credit-union", "Mock Credit Union", false),
            new SeedConnection("conn-4", "user-3", "mock-national", "Mock National Bank", false),
            // Consent expired at the bank: shows how the app handles "reconnect your bank".
            new SeedConnection("conn-5", "user-3", "mock-brokerage", "Mock Brokerage", true));

    static final List<SeedAccount> ACCOUNTS = List.of(
            account(
                    "conn-1",
                    "chk-1001",
                    "Everyday",
                    "4821",
                    AccountCategory.DEPOSIT,
                    AccountType.CHECKING,
                    "4812.10",
                    Pattern.EVERYDAY),
            account(
                    "conn-1",
                    "sav-1002",
                    "Savings",
                    "7730",
                    AccountCategory.DEPOSIT,
                    AccountType.SAVINGS,
                    "9650.00",
                    Pattern.SAVINGS),
            account(
                    "conn-2",
                    "mmf-2001",
                    "Trading cash",
                    "1190",
                    AccountCategory.DEPOSIT,
                    AccountType.MONEY_MARKET,
                    "1844.25",
                    Pattern.TRADING_CASH),
            account(
                    "conn-2",
                    "brk-2002",
                    "Portfolio",
                    "5512",
                    AccountCategory.INVESTMENT,
                    AccountType.BROKERAGE,
                    "31904.20",
                    Pattern.PORTFOLIO),
            account(
                    "conn-3",
                    "chk-3001",
                    "Checking",
                    "0457",
                    AccountCategory.DEPOSIT,
                    AccountType.CHECKING,
                    "2310.55",
                    Pattern.EVERYDAY),
            account(
                    "conn-3",
                    "sav-3002",
                    "Rainy day fund",
                    "8803",
                    AccountCategory.DEPOSIT,
                    AccountType.SAVINGS,
                    "12000.00",
                    Pattern.SAVINGS),
            account(
                    "conn-4",
                    "chk-4001",
                    "Main checking",
                    "3368",
                    AccountCategory.DEPOSIT,
                    AccountType.CHECKING,
                    "1520.00",
                    Pattern.EVERYDAY),
            account(
                    "conn-4",
                    "sav-4002",
                    "Savings",
                    "2914",
                    AccountCategory.DEPOSIT,
                    AccountType.SAVINGS,
                    "5000.00",
                    Pattern.SAVINGS),
            account(
                    "conn-4",
                    "ccd-4003",
                    "Rewards card",
                    "6620",
                    AccountCategory.LINE_OF_CREDIT,
                    AccountType.CREDIT_CARD,
                    "845.30",
                    Pattern.CREDIT_CARD),
            account(
                    "conn-5",
                    "brk-5001",
                    "Brokerage",
                    "4407",
                    AccountCategory.INVESTMENT,
                    AccountType.BROKERAGE,
                    "22000.00",
                    Pattern.PORTFOLIO),
            account(
                    "conn-5",
                    "ira-5002",
                    "Retirement",
                    "9071",
                    AccountCategory.INVESTMENT,
                    AccountType.RETIREMENT,
                    "64000.00",
                    Pattern.PORTFOLIO));

    /** Credit limit of the mock credit cards; available credit is this minus the amount owed. */
    static final BigDecimal CREDIT_LIMIT = new BigDecimal("5000.00");

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private MockBankData() {}

    private static SeedAccount account(
            String connectionId,
            String id,
            String name,
            String mask,
            AccountCategory category,
            AccountType type,
            String balance,
            Pattern pattern) {
        return new SeedAccount(connectionId, id, name, mask, category, type, new BigDecimal(balance), pattern);
    }

    /**
     * The account's transactions for the {@link #HISTORY_DAYS} days up to {@code today}, newest
     * first, with running balances worked back from the current (posted) balance.
     */
    static List<ProviderTransaction> transactions(SeedAccount account, LocalDate today) {
        List<Draft> drafts = new ArrayList<>();
        for (int back = HISTORY_DAYS - 1; back >= 0; back--) {
            LocalDate day = today.minusDays(back);
            Random random = new Random(Objects.hash(account.providerAccountId(), day.toEpochDay()));
            drafts.addAll(day(account.pattern(), day, random));
        }

        List<ProviderTransaction> out = new ArrayList<>();
        BigDecimal running = account.balance();
        drafts.sort(Comparator.comparing(Draft::date).reversed());
        int n = 0;
        for (Draft d : drafts) {
            boolean pending = !d.date().isBefore(today.minusDays(1));
            String id = account.providerAccountId() + "-" + DAY.format(d.date()) + "-" + (++n);
            BigDecimal runningBalance = null;
            if (!pending) {
                runningBalance = running;
                running = running.subtract(effect(account, d));
            }
            out.add(new ProviderTransaction(
                    id,
                    d.date(),
                    pending ? null : d.date(),
                    d.description(),
                    d.amount(),
                    d.direction(),
                    pending ? TransactionStatus.PENDING : TransactionStatus.POSTED,
                    d.category(),
                    runningBalance));
        }
        return out;
    }

    /** How a transaction moved the account's balance (for liabilities, a debit raises what is owed). */
    static BigDecimal effect(SeedAccount account, Draft d) {
        boolean raises = account.liability() ? d.direction() == Direction.DEBIT : d.direction() == Direction.CREDIT;
        return raises ? d.amount() : d.amount().negate();
    }

    record Draft(
            LocalDate date, String description, BigDecimal amount, Direction direction, TransactionCategory category) {}

    private static List<Draft> day(Pattern pattern, LocalDate day, Random r) {
        List<Draft> out = new ArrayList<>();
        int dom = day.getDayOfMonth();
        boolean lastDay = dom == day.lengthOfMonth();
        switch (pattern) {
            case EVERYDAY -> {
                if (dom == 1) out.add(debit(day, "Rent", 1150, 1150, TransactionCategory.HOUSING, r));
                if (dom == 15 || lastDay) out.add(credit(day, "Salary", 2850, 2850, TransactionCategory.INCOME, r));
                if (dom == 10) out.add(debit(day, "Electricity bill", 60, 110, TransactionCategory.UTILITIES, r));
                if (dom == 20) out.add(debit(day, "Phone bill", 45, 45, TransactionCategory.UTILITIES, r));
                if (dom == 16) out.add(debit(day, "Transfer to savings", 500, 500, TransactionCategory.TRANSFER, r));
                if (r.nextDouble() < 0.35) out.add(debit(day, "Groceries", 20, 140, TransactionCategory.GROCERIES, r));
                if (r.nextDouble() < 0.30) {
                    String what = r.nextBoolean() ? "Coffee shop" : "Restaurant";
                    out.add(debit(day, what, 4, 60, TransactionCategory.DINING, r));
                }
                if (r.nextDouble() < 0.20) out.add(debit(day, "Train ticket", 3, 40, TransactionCategory.TRANSPORT, r));
                if (r.nextDouble() < 0.10) out.add(debit(day, "Online shop", 15, 120, TransactionCategory.SHOPPING, r));
                if (r.nextDouble() < 0.04) out.add(debit(day, "Pharmacy", 8, 45, TransactionCategory.HEALTH, r));
            }
            case SAVINGS -> {
                if (dom == 16)
                    out.add(credit(day, "Transfer from checking", 500, 500, TransactionCategory.TRANSFER, r));
                if (lastDay) out.add(credit(day, "Interest", 8, 30, TransactionCategory.FEES_AND_INTEREST, r));
            }
            case TRADING_CASH -> {
                if (dom == 2) out.add(credit(day, "Transfer in", 750, 750, TransactionCategory.TRANSFER, r));
                if (r.nextDouble() < 0.08)
                    out.add(debit(day, "Settlement: buy", 50, 400, TransactionCategory.INVESTMENT, r));
                if (r.nextDouble() < 0.05)
                    out.add(credit(day, "Settlement: sell", 50, 400, TransactionCategory.INVESTMENT, r));
            }
            case PORTFOLIO -> {
                if (dom == 5) out.add(credit(day, "Contribution", 300, 300, TransactionCategory.TRANSFER, r));
                if (r.nextDouble() < 0.06) out.add(credit(day, "Dividend", 5, 60, TransactionCategory.INCOME, r));
            }
            case CREDIT_CARD -> {
                if (dom == 25) out.add(credit(day, "Payment, thank you", 600, 600, TransactionCategory.TRANSFER, r));
                if (r.nextDouble() < 0.35) out.add(debit(day, "Restaurant", 12, 90, TransactionCategory.DINING, r));
                if (r.nextDouble() < 0.20) out.add(debit(day, "Online shop", 15, 150, TransactionCategory.SHOPPING, r));
                if (r.nextDouble() < 0.15) out.add(debit(day, "Fuel", 30, 70, TransactionCategory.TRANSPORT, r));
            }
        }
        return out;
    }

    private static Draft debit(LocalDate day, String what, int min, int max, TransactionCategory category, Random r) {
        return new Draft(day, what, amount(min, max, r), Direction.DEBIT, category);
    }

    private static Draft credit(LocalDate day, String what, int min, int max, TransactionCategory category, Random r) {
        return new Draft(day, what, amount(min, max, r), Direction.CREDIT, category);
    }

    private static BigDecimal amount(int min, int max, Random r) {
        long cents = min * 100L + (max > min ? r.nextInt((max - min) * 100) : 0);
        return BigDecimal.valueOf(cents, 2);
    }
}
