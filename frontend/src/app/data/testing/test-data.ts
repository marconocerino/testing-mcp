import { Provider } from '@angular/core';
import { buildDataModel, emptyDataModel, transactionRows, type DataModel, type TransactionRow } from '../data-model';
import { DATA_SOURCE, type DataSource } from '../data-model.service';
import type { ApiTransaction, DomainSnapshot } from '../domain-api';

/**
 * Test data for specs only (never imported by app code, so never in a build): service responses
 * shaped like the accounts and orders services' OpenAPI specs, for the default mock user.
 */
export const TEST_SNAPSHOT: DomainSnapshot = {
  customer: { name: 'Jordan Doe' },
  accounts: {
    accounts: [
      { id: 'acc-everyday', connectionId: 'conn-1', providerName: 'Mock National Bank', displayName: 'Everyday', category: 'DEPOSIT', type: 'CHECKING', currency: 'USD', status: 'OPEN' },
      { id: 'acc-savings', connectionId: 'conn-1', providerName: 'Mock National Bank', displayName: 'Savings', category: 'DEPOSIT', type: 'SAVINGS', currency: 'USD', status: 'OPEN' },
      { id: 'acc-cash', connectionId: 'conn-2', providerName: 'Mock Brokerage', displayName: 'Trading cash', category: 'DEPOSIT', type: 'MONEY_MARKET', currency: 'USD', status: 'OPEN' },
      { id: 'acc-portfolio', connectionId: 'conn-2', providerName: 'Mock Brokerage', displayName: 'Portfolio', category: 'INVESTMENT', type: 'BROKERAGE', currency: 'USD', status: 'OPEN' },
    ],
    unavailableConnections: [],
  },
  balances: {
    balances: [
      { accountId: 'acc-everyday', current: 4812.1, available: 4700.1, currency: 'USD', asOf: '2026-11-27T10:42:00Z' },
      { accountId: 'acc-savings', current: 9650, available: 9650, currency: 'USD', asOf: '2026-11-27T10:42:00Z' },
      { accountId: 'acc-cash', current: 1844.25, available: 1844.25, currency: 'USD', asOf: '2026-11-27T10:42:00Z' },
      { accountId: 'acc-portfolio', current: 31904.2, currency: 'USD', asOf: '2026-11-27T10:42:00Z' },
    ],
    unavailableConnections: [],
  },
  summary: { currency: 'USD', totalBalance: 48210.55, cash: 16306.35, invested: 31904.2, owed: 0, todayChange: 412.3, asOf: '2026-11-27T10:42:00Z', unavailableConnections: [] },
  spending: {
    month: '2026-11',
    currency: 'USD',
    total: 2318.4,
    categories: [
      { category: 'HOUSING', amount: 1150 },
      { category: 'GROCERIES', amount: 486.2 },
      { category: 'TRANSPORT', amount: 264.8 },
      { category: 'DINING', amount: 231.4 },
      { category: 'UTILITIES', amount: 186 },
    ],
    unavailableConnections: [],
  },
  orders: {
    orders: [
      order('ord-1', '2026-11-24T15:10:00Z', 'ALPN', 'BUY', 10, 'FILLED', 1285.5),
      order('ord-2', '2026-11-24T14:00:00Z', 'VELO', 'SELL', 5, 'PENDING', 0, 54.15),
      order('ord-3', '2026-11-23T15:00:00Z', 'NRTH', 'BUY', 20, 'REJECTED', 0),
      order('ord-4', '2026-11-22T15:00:00Z', 'MERI', 'BUY', 3, 'CANCELLED', 0, 47.65),
      order('ord-5', '2026-11-21T15:00:00Z', 'CRSL', 'SELL', 8, 'PARTIALLY_FILLED', 287.79, 72),
      order('ord-6', '2026-11-20T15:00:00Z', 'ALPN', 'BUY', 2, 'FILLED', 256.8),
      order('ord-7', '2026-11-19T15:00:00Z', 'VELO', 'BUY', 12, 'FILLED', 649.8),
    ],
  },
};

function order(id: string, createdAt: string, symbol: string, side: 'BUY' | 'SELL', quantity: number, status: DomainSnapshot['orders']['orders'][number]['status'], total: number, limitPrice?: number) {
  return { id, symbol, side, type: limitPrice ? ('LIMIT' as const) : ('MARKET' as const), quantity, ...(limitPrice ? { limitPrice } : {}), status, filledQuantity: total > 0 ? quantity : 0, fees: 0, total, currency: 'USD', createdAt, updatedAt: createdAt };
}

const DESCRIPTIONS = ['Salary', 'Groceries', 'Rent', 'Coffee shop', 'Transfer in', 'Electricity bill', 'Restaurant', 'Train ticket'];

/** 18 transactions per account in November 2026, newest first, the last two days pending. */
export function testTransactions(accountId: string): ApiTransaction[] {
  const seed = [...accountId].reduce((n, c) => n + c.charCodeAt(0), 0);
  return Array.from({ length: 18 }, (_, i) => {
    const day = 27 - Math.floor(i * 1.4);
    const description = DESCRIPTIONS[(i + seed) % DESCRIPTIONS.length]!;
    const credit = description === 'Salary' || description === 'Transfer in';
    const amount = ((i * 37 + seed) % 9000) / 100 + 5;
    const pending = day >= 26;
    return {
      id: `${accountId}-t${i + 1}`,
      accountId,
      transactionDate: `2026-11-${String(day).padStart(2, '0')}`,
      ...(pending ? {} : { postedDate: `2026-11-${String(day).padStart(2, '0')}`, runningBalance: 1000 - i * 10 }),
      description,
      amount,
      direction: credit ? ('CREDIT' as const) : ('DEBIT' as const),
      signedAmount: credit ? amount : -amount,
      status: pending ? ('PENDING' as const) : ('POSTED' as const),
    };
  });
}

/** The data model the default views get from TEST_SNAPSHOT. */
export function testDataModel(): DataModel {
  return buildDataModel(TEST_SNAPSHOT, 'UTC');
}

/** A data model with no accounts and no orders. */
export function emptyTestDataModel(): DataModel {
  return { ...testDataModel(), accounts: [], orders: [], recentOrders: [] };
}

/** A data source that answers from memory, like the services would. */
export function testDataSource(model: () => DataModel = testDataModel): DataSource & { transactionCalls: unknown[][] } {
  const transactionCalls: unknown[][] = [];
  return {
    transactionCalls,
    model: async () => model(),
    transactions: async (accountId: string, from?: string, to?: string) => {
      transactionCalls.push([accountId, from, to]);
      return transactionRows(testTransactions(accountId).filter((t) => (!from || t.transactionDate >= from) && (!to || t.transactionDate <= to)));
    },
  };
}

/** Provides test data instead of the domain services. */
export function provideTestData(model: () => DataModel = testDataModel): Provider {
  return { provide: DATA_SOURCE, useFactory: () => testDataSource(model) };
}

export { emptyDataModel, type TransactionRow };
