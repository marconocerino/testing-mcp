import { HttpClient, HttpInterceptorFn, HttpParams } from '@angular/common/http';
import { inject, Injectable, InjectionToken } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/**
 * Client for the domain services (E2), reached same-origin under `/api` (dev proxy, nginx in
 * Docker). Response types mirror each service's OpenAPI spec
 * (`services/<name>/src/main/resources/static/openapi.yaml`). Domain traffic only: agent traffic
 * goes through `AgentTransport` (rule 3).
 */
export const API_BASE = '/api';

/**
 * The calling user. MVP stand-in until SSO (deferred, docs/decisions.md): the services scope every
 * request by the `X-User-Id` header. The mock users are user-1, user-2 and user-3.
 */
export const CURRENT_USER_ID = new InjectionToken<string>('CurrentUserId', { factory: () => 'user-1' });

/** Adds the user header to domain-service requests (and nothing else). */
export const userHeaderInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(`${API_BASE}/`)) return next(req);
  return next(req.clone({ setHeaders: { 'X-User-Id': inject(CURRENT_USER_ID) } }));
};

// --- accounts-service ---------------------------------------------------------------------------

export type AccountCategory = 'DEPOSIT' | 'INVESTMENT' | 'LOAN' | 'LINE_OF_CREDIT';

export interface ConnectionIssue {
  connectionId: string;
  providerName: string;
  code: 'CONSENT_EXPIRED' | 'PROVIDER_UNAVAILABLE' | 'RATE_LIMITED' | 'ACCOUNT_NOT_FOUND';
  message: string;
}

export interface ApiAccount {
  id: string;
  connectionId: string;
  providerName: string;
  displayName: string;
  maskedNumber?: string;
  category: AccountCategory;
  type: string;
  currency: string;
  status: 'OPEN' | 'CLOSED';
}

export interface ApiBalance {
  accountId: string;
  current: number;
  available?: number;
  currency: string;
  asOf: string;
}

export interface ApiTransaction {
  id: string;
  accountId: string;
  transactionDate: string;
  postedDate?: string;
  description: string;
  amount: number;
  direction: 'DEBIT' | 'CREDIT';
  signedAmount: number;
  status: 'PENDING' | 'POSTED';
  category?: string;
  runningBalance?: number;
}

export interface ApiSummary {
  currency: string;
  totalBalance: number;
  cash: number;
  invested: number;
  owed: number;
  todayChange: number;
  asOf: string;
  unavailableConnections: ConnectionIssue[];
}

export interface ApiSpending {
  month: string;
  currency: string;
  total: number;
  categories: { category: string; amount: number }[];
  unavailableConnections: ConnectionIssue[];
}

// --- orders-service -----------------------------------------------------------------------------

export type OrderStatus = 'PENDING' | 'PARTIALLY_FILLED' | 'FILLED' | 'CANCELLED' | 'REJECTED';

export interface ApiOrder {
  id: string;
  symbol: string;
  side: 'BUY' | 'SELL';
  type: 'MARKET' | 'LIMIT';
  quantity: number;
  limitPrice?: number;
  status: OrderStatus;
  filledQuantity: number;
  averageFillPrice?: number;
  fees: number;
  total: number;
  currency: string;
  createdAt: string;
  updatedAt: string;
}

/** Everything the default data model is built from. */
export interface DomainSnapshot {
  customer: { name: string };
  accounts: { accounts: ApiAccount[]; unavailableConnections: ConnectionIssue[] };
  balances: { balances: ApiBalance[]; unavailableConnections: ConnectionIssue[] };
  summary: ApiSummary;
  spending: ApiSpending;
  orders: { orders: ApiOrder[] };
}

/** Most transactions fetched for one view; the table pages them on screen. */
export const MAX_TRANSACTIONS = 2000;

@Injectable({ providedIn: 'root' })
export class DomainApi {
  private readonly http = inject(HttpClient);

  private get<T>(path: string, params?: HttpParams): Promise<T> {
    return firstValueFrom(this.http.get<T>(`${API_BASE}${path}`, { params }));
  }

  /** Reads everything the default views need, in parallel. */
  async snapshot(): Promise<DomainSnapshot> {
    const [customer, accounts, balances, summary, spending, orders] = await Promise.all([
      this.get<DomainSnapshot['customer']>('/customers/current'),
      this.get<DomainSnapshot['accounts']>('/accounts'),
      this.get<DomainSnapshot['balances']>('/balances'),
      this.get<ApiSummary>('/summary'),
      this.get<ApiSpending>('/spending'),
      this.get<DomainSnapshot['orders']>('/orders'),
    ]);
    return { customer, accounts, balances, summary, spending, orders };
  }

  /** An account's transactions in a date window (service default: the last 30 days), every page. */
  async transactions(accountId: string, from?: string, to?: string): Promise<ApiTransaction[]> {
    const out: ApiTransaction[] = [];
    let cursor: string | undefined;
    do {
      let params = new HttpParams().set('limit', 500);
      if (from) params = params.set('from', from);
      if (to) params = params.set('to', to);
      if (cursor) params = params.set('cursor', cursor);
      const page = await this.get<{ transactions: ApiTransaction[]; nextCursor?: string }>(
        `/accounts/${encodeURIComponent(accountId)}/transactions`,
        params,
      );
      out.push(...page.transactions);
      cursor = page.nextCursor;
    } while (cursor && out.length < MAX_TRANSACTIONS);
    return out;
  }
}
