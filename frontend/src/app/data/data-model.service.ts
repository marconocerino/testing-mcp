import { inject, Injectable, InjectionToken, Injector, signal } from '@angular/core';
import { buildDataModel, type DataModel, emptyDataModel, transactionRows, type TransactionRow } from './data-model';
import { DomainApi } from './domain-api';

/** Where the app's data comes from. The default reads the domain services; tests provide their own. */
export interface DataSource {
  /** The full data model for the default views. */
  model(): Promise<DataModel>;
  /** An account's transactions in a date window (inclusive, YYYY-MM-DD), newest first. */
  transactions(accountId: string, from?: string, to?: string): Promise<TransactionRow[]>;
}

export const DATA_SOURCE = new InjectionToken<DataSource>('DataSource', {
  factory: () => {
    const api = inject(DomainApi);
    return {
      model: async () => buildDataModel(await api.snapshot()),
      transactions: async (accountId, from, to) => transactionRows(await api.transactions(accountId, from, to)),
    };
  },
});

export type DataStatus = 'idle' | 'loading' | 'ready' | 'error';

/**
 * The app's data model (E4-S1): loaded from the domain services, shared by every surface. Surfaces
 * get it when they are created, and again whenever it reloads (SurfaceSessionService), so a
 * refresh updates what is on screen without re-sending any component tree.
 */
@Injectable({ providedIn: 'root' })
export class DataModelService {
  private readonly injector = inject(Injector);
  private readonly _model = signal<DataModel | undefined>(undefined);
  private readonly _status = signal<DataStatus>('idle');
  private readonly _error = signal<string | undefined>(undefined);
  private pending?: Promise<void>;

  /** The latest model; undefined until the first load succeeds. */
  readonly model = this._model.asReadonly();
  readonly status = this._status.asReadonly();
  /** A readable reason when the last load failed. */
  readonly error = this._error.asReadonly();

  /** Resolved on first use, so views that never load data don't need the HTTP client. */
  private source(): DataSource {
    return this.injector.get(DATA_SOURCE);
  }

  /** The latest model, or an empty one of the same shape before data arrives. */
  current(): DataModel {
    return structuredClone(this._model() ?? emptyDataModel());
  }

  /** Loads (or reloads) the model. Concurrent calls share one request. Never rejects. */
  load(): Promise<void> {
    this.pending ??= (async () => {
      this._status.set('loading');
      try {
        this._model.set(await this.source().model());
        this._error.set(undefined);
        this._status.set('ready');
      } catch (e) {
        console.error('[data] Could not load the data model.', e);
        this._error.set(describe(e));
        this._status.set('error');
      } finally {
        this.pending = undefined;
      }
    })();
    return this.pending;
  }

  /** Loads the model if it isn't there yet. */
  async ensureLoaded(): Promise<void> {
    if (!this._model()) await this.load();
  }

  transactions(accountId: string, from?: string, to?: string): Promise<TransactionRow[]> {
    return this.source().transactions(accountId, from, to);
  }
}

function describe(e: unknown): string {
  const status = (e as { status?: number } | null)?.status;
  if (status === 0 || status === 502 || status === 503 || status === 504) return 'The accounts or orders service is not reachable.';
  const detail = (e as { error?: { detail?: string } } | null)?.error?.detail;
  if (detail) return detail;
  return 'Something went wrong while loading your data.';
}
