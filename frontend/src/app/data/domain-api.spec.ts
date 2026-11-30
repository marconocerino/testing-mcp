import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CURRENT_USER_ID, DomainApi, userHeaderInterceptor } from './domain-api';

describe('E4-S1: domain-service client', () => {
  let api: DomainApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([userHeaderInterceptor])),
        provideHttpClientTesting(),
        { provide: CURRENT_USER_ID, useValue: 'user-2' },
      ],
    });
    api = TestBed.inject(DomainApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('reads the snapshot from both services, as the calling user', async () => {
    const result = api.snapshot();
    const urls = ['/api/customers/current', '/api/accounts', '/api/balances', '/api/summary', '/api/spending', '/api/orders'];
    for (const url of urls) {
      const req = http.expectOne(url);
      expect(req.request.headers.get('X-User-Id')).toBe('user-2');
      req.flush({ url });
    }
    expect(Object.keys(await result)).toEqual(['customer', 'accounts', 'balances', 'summary', 'spending', 'orders']);
  });

  it('follows the cursor until every transaction in the window is read', async () => {
    const result = api.transactions('acc 1', '2026-11-01', '2026-11-27');
    const first = http.expectOne((r) => r.url === '/api/accounts/acc%201/transactions' && !r.params.has('cursor'));
    expect(first.request.params.get('from')).toBe('2026-11-01');
    expect(first.request.params.get('to')).toBe('2026-11-27');
    first.flush({ transactions: [{ id: 't1' }], nextCursor: 'c2' });
    await Promise.resolve();
    const second = http.expectOne((r) => r.params.get('cursor') === 'c2');
    second.flush({ transactions: [{ id: 't2' }] });
    expect((await result).map((t) => t.id)).toEqual(['t1', 't2']);
  });

  it('adds the user header only to domain-service requests', () => {
    TestBed.inject(HttpClient).get('/assets/config.json').subscribe();
    expect(http.expectOne('/assets/config.json').request.headers.has('X-User-Id')).toBe(false);
  });
});
