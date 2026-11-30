import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter, Router } from '@angular/router';
import { provideA2Ui } from '@a2ui/angular';
import { provideCopilotChatConfiguration } from '@copilotkit/angular';
import { UiDateFieldComponent } from '@app/ui';
import { App } from '../app';
import { routes, SCREENS } from '../app.routes';
import { a2uiConfig } from '../catalog/catalog';
import { provideCatalogRenderer } from '../catalog/catalog-renderer.service';
import { DATA_SOURCE, DataModelService } from '../data/data-model.service';
import { emptyTestDataModel, provideTestData, TEST_SNAPSHOT, testDataModel, testDataSource, testTransactions } from '../data/testing/test-data';
import { ActionRouter, provideActionHandlers } from '../surface/action-router';
import { SurfaceSessionService } from '../surface/surface-session.service';
import { AgentTransport, provideAgentTransport } from '../transport/agent-transport';
import { TRADING_AGENT_ID } from '../transport/copilotkit-transport';
import { MockTransport } from '../transport/mock-transport';
import { provideTestCopilotKit } from '../transport/testing/test-copilotkit';
import { provideScreenActions } from './screen-actions';
import { screenMessages } from './screen-spec';

const settle = () => new Promise((r) => setTimeout(r, 0));
/** Lets data loads, handlers and rendering finish. */
async function stable(fixture: { whenStable(): Promise<unknown> }) {
  for (let i = 0; i < 4; i++) {
    await fixture.whenStable();
    await settle();
  }
}

async function renderAt(url: string, data: () => Record<string, unknown> = testDataModel, source = testDataSource(data)) {
  TestBed.configureTestingModule({
    imports: [App],
    providers: [
      provideRouter(routes),
      provideA2Ui(a2uiConfig()),
      provideCatalogRenderer(),
      provideAgentTransport(MockTransport),
      provideTestCopilotKit(),
      provideCopilotChatConfiguration({ agentId: TRADING_AGENT_ID }),
      provideActionHandlers({ showAccount: 'agent', openOrderTicket: 'agent', filterTransactions: 'agent' }),
      provideScreenActions(),
      { provide: DATA_SOURCE, useValue: source },
    ],
  });
  const fixture = TestBed.createComponent(App);
  await TestBed.inject(Router).navigateByUrl(url);
  await stable(fixture);
  const main = () => fixture.nativeElement.querySelector('main') as HTMLElement;
  return { fixture, main, source };
}

const rows = (el: Element, tableIndex = 0) => [...el.querySelectorAll('table')[tableIndex]!.querySelectorAll('tr.mat-mdc-row')];
const cells = (row: Element) => [...row.querySelectorAll('td')].map((td) => td.textContent?.trim());
const emptyData = emptyTestDataModel;

describe('E4: default view specs', () => {
  it('each is a versioned JSON spec with a title and a description, on its own surface', () => {
    expect(SCREENS.map((s) => s.id)).toEqual(['dashboard', 'accounts', 'orders']);
    for (const spec of SCREENS) {
      expect(spec.version, spec.id).toBeGreaterThanOrEqual(1);
      expect(spec.title).toBeTruthy();
      expect(spec.description.length, spec.id).toBeGreaterThan(40);
    }
  });

  it('every spec passes validation, with data and with empty data (empty states applied)', () => {
    TestBed.configureTestingModule({
      providers: [provideA2Ui(a2uiConfig()), provideCatalogRenderer(), provideAgentTransport(MockTransport), provideScreenActions(), provideRouter([]), provideTestData()],
    });
    const session = TestBed.inject(SurfaceSessionService);
    for (const data of [testDataModel(), emptyData()]) {
      for (const spec of SCREENS) {
        session.load(screenMessages(spec, data));
        expect(session.state(spec.id)()?.status, `${spec.id}`).toBe('ready');
      }
    }
  });

  it('contains bindings, never figures (rule 5)', () => {
    const json = JSON.stringify(SCREENS);
    for (const b of TEST_SNAPSHOT.balances.balances) expect(json).not.toContain(String(b.current));
    expect(json).not.toContain(String(TEST_SNAPSHOT.summary.totalBalance));
  });
});

describe('E4-S2: Dashboard', () => {
  it('shows total balance, cash and invested, the accounts and the five most recent orders with status', async () => {
    const { main } = await renderAt('/dashboard');
    const stats = [...main().querySelectorAll('.ui-stat')].map((s) =>
      [...s.querySelectorAll('.ui-stat__label, .ui-stat__value, .ui-stat__change, .ui-stat__caption')].map((x) => x.textContent?.replace(/\s+/g, ' ').trim()).join(' | '),
    );
    expect(stats).toEqual([
      'Total balance | $48,210.55 | +$412.30 today',
      'Invested | $31,904.20 | In your Portfolio account',
      'Cash | $16,306.35 | Across 3 accounts',
    ]);
    expect(main().textContent).toContain('Data as of Nov 27, 10:42');
    expect(rows(main(), 0).map(cells)[0]).toEqual(['Everyday', 'Checking', '$4,812.10']);
    expect(rows(main(), 0)).toHaveLength(4);
    expect(rows(main(), 1)).toHaveLength(5);
    expect(rows(main(), 1)[0]!.querySelector('ui-badge')?.textContent?.trim()).toBe('filled');
  });

  it('updates values from the data model without reloading the view', async () => {
    const { fixture, main } = await renderAt('/dashboard');
    TestBed.inject(SurfaceSessionService).load([{ version: 'v0.9', updateDataModel: { surfaceId: 'dashboard', path: '/totals/cash', value: 20000 } }]);
    await fixture.whenStable();
    expect(main().textContent).toContain('$20,000.00');
  });

  it('shows empty states with a next step when there are no accounts or orders', async () => {
    const { fixture, main } = await renderAt('/dashboard', emptyData);
    const empties = [...main().querySelectorAll('.ui-empty-state')];
    expect(empties.map((e) => e.querySelector('p')?.textContent)).toEqual(['No accounts yet', 'No orders yet']);
    empties[0]!.querySelector('button')!.click();
    await settle();
    await fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/accounts');
  });

  it('"View all" opens the matching tab', async () => {
    const { fixture, main } = await renderAt('/dashboard');
    const viewAll = [...main().querySelectorAll('button')].filter((b) => b.textContent?.trim() === 'View all');
    expect(viewAll).toHaveLength(2);
    viewAll[1]!.click(); // the Recent orders card's link
    await settle();
    await fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/orders');
  });
});

describe('E4-S3: Accounts and transactions', () => {

  it('lists all accounts with name, type, currency and balance, and starts on the first account', async () => {
    const { main } = await renderAt('/accounts');
    expect(rows(main(), 0).map(cells)).toEqual([
      ['Everyday', 'Checking', 'USD', '$4,812.10'],
      ['Savings', 'Savings', 'USD', '$9,650.00'],
      ['Trading cash', 'Money market', 'USD', '$1,844.25'],
      ['Portfolio', 'Brokerage', 'USD', '$31,904.20'],
    ]);
    expect(main().textContent).toContain('Everyday: transactions');
    expect(rows(main(), 1)).toHaveLength(10); // page 1 of 18
    expect(main().querySelector('mat-paginator')).toBeTruthy();
    expect(cells(rows(main(), 1)[0]!)[1]).toBe(`${testTransactions('acc-everyday')[0]!.description} (pending)`);
  });

  it('picking an account shows its transactions with date, description, amount and running balance', async () => {
    const { fixture, main } = await renderAt('/accounts');
    (rows(main(), 0)[1] as HTMLElement).click();
    await stable(fixture);
    expect(main().textContent).toContain('Savings: transactions');
    expect([...main().querySelectorAll('table')[1]!.querySelectorAll('th')].map((th) => th.textContent?.trim())).toEqual(['Date', 'Description', 'Amount', 'Running balance']);
    expect(cells(rows(main(), 1)[2]!)[1]).toBe(testTransactions('acc-savings')[2]!.description);
  });

  it('filters transactions by date range with the date fields, through the accounts service', async () => {
    const { fixture, main, source } = await renderAt('/accounts');
    const [from] = fixture.debugElement.queryAll(By.directive(UiDateFieldComponent));
    from!.componentInstance.valueChange.emit('2026-11-20');
    await stable(fixture);
    expect(source.transactionCalls.at(-1)).toEqual(['acc-everyday', '2026-11-20', undefined]);
    const expected = testTransactions('acc-everyday').filter((t) => t.transactionDate >= '2026-11-20');
    expect(rows(main(), 1)).toHaveLength(Math.min(10, expected.length));
    expect(expected.length).toBeLessThan(18);
  });

  it('selection and filtering are allow-listed handlers, not agent calls', async () => {
    await renderAt('/accounts');
    const send = vi.spyOn(TestBed.inject(AgentTransport), 'sendAction');
    expect(TestBed.inject(ActionRouter).allowed).toEqual(expect.arrayContaining(['selectAccount', 'applyTransactionFilter', 'goTo']));
    expect(send).not.toHaveBeenCalled();
  });

  it('keeps the selection when switching tabs and back', async () => {
    const { fixture, main } = await renderAt('/accounts');
    (rows(main(), 0)[2] as HTMLElement).click();
    await stable(fixture);
    await TestBed.inject(Router).navigateByUrl('/orders');
    await fixture.whenStable();
    await TestBed.inject(Router).navigateByUrl('/accounts');
    await fixture.whenStable();
    expect(main().textContent).toContain('Trading cash: transactions');
  });
});

describe('E4: Orders', () => {
  it('lists every order with date, symbol, side, quantity, total and status', async () => {
    const { main } = await renderAt('/orders');
    expect(rows(main())).toHaveLength(TEST_SNAPSHOT.orders.orders.length);
    expect(cells(rows(main())[0]!)).toEqual(['Nov 24, 2026', 'ALPN', 'Buy', '10', '$1,285.50', 'filled']);
    expect(main().textContent).toContain('Paper trading');
  });

  it('shows an empty state when there are no orders', async () => {
    const { main } = await renderAt('/orders', emptyData);
    expect(main().querySelector('.ui-empty-state')?.textContent).toContain('No orders yet');
  });
});

describe('E4: navigation actions', () => {
  it('goTo opens only known tabs', async () => {
    const { fixture } = await renderAt('/orders');
    const router = TestBed.inject(ActionRouter);
    router.dispatch({ name: 'goTo', surfaceId: 'orders', sourceComponentId: 'x', context: { to: 'https://evil.example' } });
    await settle();
    await fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/orders');
    router.dispatch({ name: 'goTo', surfaceId: 'orders', sourceComponentId: 'x', context: { to: 'dashboard' } });
    await settle();
    await fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/dashboard');
  });
});

describe('E4-S1: data from the domain services', () => {
  it('views wait for the data model, then render it', async () => {
    const { main } = await renderAt('/dashboard');
    expect(TestBed.inject(DataModelService).status()).toBe('ready');
    expect(main().textContent).toContain('$48,210.55');
  });

  it('a failed load shows a readable error with a retry, and retrying builds the view', async () => {
    let fail = true;
    const source = testDataSource();
    const flaky = { ...source, model: () => (fail ? Promise.reject({ status: 0 }) : source.model()) };
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const { fixture, main } = await renderAt('/dashboard', testDataModel, flaky as typeof source);
    expect(main().textContent).toContain("Couldn't load your data");
    expect(main().textContent).toContain('not reachable');

    fail = false;
    main().querySelector<HTMLButtonElement>('.ui-empty-state button')!.click();
    await stable(fixture);
    expect(main().textContent).toContain('$48,210.55');
  });

  it('a reload updates views that are already on screen', async () => {
    let cash = 16306.35;
    const { fixture, main } = await renderAt('/dashboard', () => ({ ...testDataModel(), totals: { ...(testDataModel()['totals'] as object), cash } }));
    expect(main().textContent).toContain('$16,306.35');
    cash = 20000;
    await TestBed.inject(DataModelService).load();
    await stable(fixture);
    expect(main().textContent).toContain('$20,000.00');
  });
});
