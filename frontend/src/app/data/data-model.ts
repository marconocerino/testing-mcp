import type { AccountCategory, ApiTransaction, ConnectionIssue, DomainSnapshot } from './domain-api';

/**
 * The data model every surface binds to, default or generated (rule 5: specs bind by path, the
 * agent never sends figures). Built from the domain services' responses; its paths are what
 * the agent prompt lists (services/agent-service/src/prompt.ts, DATA_PATHS).
 */
export type DataModel = Record<string, unknown>;

/** A row of the accounts screen's transactions table (/ui/transactions). */
export interface TransactionRow {
  id: string;
  accountId: string;
  date: string;
  description: string;
  /** Positive for money in, negative for money out. */
  amount: number;
  runningBalance?: number;
}

/** The model's shape before data arrives: lists empty, values absent. */
export function emptyDataModel(): DataModel {
  return { user: {}, totals: {}, accounts: [], orders: [], recentOrders: [], spending: {}, summary: {}, ui: {} };
}

const TYPE_LABELS: Record<string, string> = {
  CHECKING: 'Checking',
  SAVINGS: 'Savings',
  MONEY_MARKET: 'Money market',
  CD: 'Certificate of deposit',
  BROKERAGE: 'Brokerage',
  RETIREMENT: 'Retirement',
  CREDIT_CARD: 'Credit card',
  MORTGAGE: 'Mortgage',
  LOAN: 'Loan',
  OTHER: 'Other',
};

const LIABILITIES: readonly AccountCategory[] = ['LOAN', 'LINE_OF_CREDIT'];

const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;

/** "Data as of Nov 27, 10:42", plus any bank that needs attention. */
export function asOfText(asOf: string, issues: readonly ConnectionIssue[], timeZone?: string): string {
  const at = new Date(asOf);
  const day = new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric', timeZone }).format(at);
  const time = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit', hour12: false, timeZone }).format(at);
  const banks = [...new Set(issues.map((i) => (i.code === 'CONSENT_EXPIRED' ? `reconnect ${i.providerName}` : `${i.providerName} unavailable`)))];
  return `Data as of ${day}, ${time}` + (banks.length ? ` · ${banks.join(', ')}` : '');
}

/** Maps the services' responses to the view data model. Pure, so it is easy to test. */
export function buildDataModel(s: DomainSnapshot, timeZone?: string): DataModel {
  const balances = new Map(s.balances.balances.map((b) => [b.accountId, b]));
  const accounts = s.accounts.accounts.map((a) => {
    const b = balances.get(a.id);
    // Amounts owed show as negative balances.
    const sign = LIABILITIES.includes(a.category) ? -1 : 1;
    return {
      id: a.id,
      name: a.displayName,
      type: TYPE_LABELS[a.type] ?? a.type,
      category: a.category,
      provider: a.providerName,
      balance: b ? sign * b.current : null,
      available: b?.available ?? null,
      currency: a.currency,
    };
  });

  const orders = s.orders.orders.map((o) => ({
    id: o.id,
    placed: o.createdAt.slice(0, 10),
    symbol: o.symbol,
    side: o.side === 'BUY' ? 'Buy' : 'Sell',
    type: o.type === 'MARKET' ? 'Market' : 'Limit',
    quantity: o.quantity,
    // What filled; for an open limit order, its value at the limit.
    total: o.total > 0 ? o.total : o.limitPrice != null ? Math.round(o.quantity * o.limitPrice * 100) / 100 : null,
    status: o.status.toLowerCase().replace(/_/g, ' '),
  }));

  const cashAccounts = s.accounts.accounts.filter((a) => a.category === 'DEPOSIT');
  const investmentAccounts = s.accounts.accounts.filter((a) => a.category === 'INVESTMENT');
  const issues = [...s.accounts.unavailableConnections, ...s.summary.unavailableConnections];

  return {
    user: { name: s.customer.name },
    totals: { balance: s.summary.totalBalance, cash: s.summary.cash, invested: s.summary.invested, owed: s.summary.owed, todayChange: s.summary.todayChange },
    accounts,
    orders,
    recentOrders: orders.slice(0, 5),
    spending: spendingModel(s.spending),
    // Short texts shown next to figures; data, so they live here, not in specs.
    summary: {
      asOf: asOfText(s.summary.asOf, issues, timeZone),
      cashCaption: `Across ${plural(cashAccounts.length, 'account', 'accounts')}`,
      investedCaption:
        investmentAccounts.length === 1
          ? `In your ${investmentAccounts[0]!.displayName} account`
          : investmentAccounts.length
            ? `Across ${investmentAccounts.length} investment accounts`
            : 'No investment accounts',
    },
    ui: {},
  };
}

function spendingModel(s: DomainSnapshot['spending']) {
  const by = new Map(s.categories.map((c) => [c.category, c.amount]));
  const pick = (c: string) => by.get(c) ?? 0;
  const named = pick('HOUSING') + pick('GROCERIES') + pick('TRANSPORT') + pick('DINING');
  const [year, month] = s.month.split('-').map(Number);
  return {
    month: new Intl.DateTimeFormat('en-US', { month: 'long', timeZone: 'UTC' }).format(Date.UTC(year!, month! - 1, 1)),
    total: s.total,
    rent: pick('HOUSING'),
    groceries: pick('GROCERIES'),
    transport: pick('TRANSPORT'),
    eatingOut: pick('DINING'),
    other: Math.round((s.total - named) * 100) / 100,
  };
}

/** Maps the service's transactions to table rows; pending ones say so. */
export function transactionRows(transactions: readonly ApiTransaction[]): TransactionRow[] {
  return transactions.map((t) => ({
    id: t.id,
    accountId: t.accountId,
    date: t.transactionDate,
    description: t.status === 'PENDING' ? `${t.description} (pending)` : t.description,
    amount: t.signedAmount,
    ...(t.runningBalance != null ? { runningBalance: t.runningBalance } : {}),
  }));
}
