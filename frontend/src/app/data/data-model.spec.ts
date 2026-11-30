import { asOfText, buildDataModel, transactionRows } from './data-model';
import { TEST_SNAPSHOT, testTransactions } from './testing/test-data';

describe('E4-S1: data model built from the domain services', () => {
  const model = buildDataModel(TEST_SNAPSHOT, 'UTC');

  it('keeps the paths specs and the agent prompt bind to', () => {
    expect(Object.keys(model).sort()).toEqual(['accounts', 'orders', 'recentOrders', 'spending', 'summary', 'totals', 'ui', 'user']);
    expect(model['user']).toEqual({ name: 'Jordan Doe' });
    expect(model['totals']).toEqual({ balance: 48210.55, cash: 16306.35, invested: 31904.2, owed: 0, todayChange: 412.3 });
  });

  it('joins accounts with their balances and readable types', () => {
    expect((model['accounts'] as object[])[0]).toEqual({
      id: 'acc-everyday',
      name: 'Everyday',
      type: 'Checking',
      category: 'DEPOSIT',
      provider: 'Mock National Bank',
      balance: 4812.1,
      available: 4700.1,
      currency: 'USD',
    });
  });

  it('shows what is owed on a credit card as a negative balance', () => {
    const withCard = buildDataModel({
      ...TEST_SNAPSHOT,
      accounts: { ...TEST_SNAPSHOT.accounts, accounts: [{ ...TEST_SNAPSHOT.accounts.accounts[0]!, id: 'card', category: 'LINE_OF_CREDIT', type: 'CREDIT_CARD' }] },
      balances: { ...TEST_SNAPSHOT.balances, balances: [{ accountId: 'card', current: 845.3, available: 4154.7, currency: 'USD', asOf: '2026-11-27T10:42:00Z' }] },
    });
    expect((withCard['accounts'] as { balance: number; type: string }[])[0]).toMatchObject({ balance: -845.3, type: 'Credit card' });
  });

  it('maps orders to rows the tables show, newest five as recent orders', () => {
    const orders = model['orders'] as Record<string, unknown>[];
    expect(orders[0]).toEqual({ id: 'ord-1', placed: '2026-11-24', symbol: 'ALPN', side: 'Buy', type: 'Market', quantity: 10, total: 1285.5, status: 'filled' });
    expect(orders.map((o) => o['status'])).toEqual(['filled', 'pending', 'rejected', 'cancelled', 'partially filled', 'filled', 'filled']);
    // An open limit order shows its value at the limit; a rejected market order has none.
    expect(orders[1]!['total']).toBe(270.75);
    expect(orders[2]!['total']).toBeNull();
    expect(model['recentOrders']).toEqual(orders.slice(0, 5));
  });

  it('writes the captions next to the figures', () => {
    expect(model['summary']).toEqual({ asOf: 'Data as of Nov 27, 10:42', cashCaption: 'Across 3 accounts', investedCaption: 'In your Portfolio account' });
  });

  it('names banks that need attention next to the as-of time', () => {
    const text = asOfText('2026-11-27T10:42:00Z', [
      { connectionId: 'conn-5', providerName: 'Mock Brokerage', code: 'CONSENT_EXPIRED', message: '' },
      { connectionId: 'conn-5', providerName: 'Mock Brokerage', code: 'CONSENT_EXPIRED', message: '' },
    ], 'UTC');
    expect(text).toBe('Data as of Nov 27, 10:42 · reconnect Mock Brokerage');
  });

  it('sums spending into the categories the prompt lists', () => {
    expect(model['spending']).toEqual({ month: 'November', total: 2318.4, rent: 1150, groceries: 486.2, transport: 264.8, eatingOut: 231.4, other: 186 });
  });

  it('turns transactions into signed table rows, marking pending ones', () => {
    const rows = transactionRows(testTransactions('acc-everyday'));
    expect(rows[0]).toMatchObject({ date: '2026-11-27', description: expect.stringMatching(/\(pending\)$/) });
    expect(rows[0]).not.toHaveProperty('runningBalance');
    const posted = rows.find((r) => !r.description.endsWith('(pending)'))!;
    expect(posted.runningBalance).toBeTypeOf('number');
  });
});
