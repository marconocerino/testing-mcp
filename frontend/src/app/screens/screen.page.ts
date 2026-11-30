import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { UiEmptyStateComponent } from '@app/ui';
import { DataModelService } from '../data/data-model.service';
import { ActionRouter } from '../surface/action-router';
import { SurfaceHostComponent } from '../surface/surface-host.component';
import { SurfaceSessionService } from '../surface/surface-session.service';
import { type ScreenSpec, screenMessages } from './screen-spec';

/**
 * A default view (Dashboard, Accounts, Orders): renders its hand-authored spec on its own surface
 * through the same session and validation as generated views, once the data model has loaded
 * from the domain services. The route's data holds the spec. The surface is kept when the user
 * switches tabs, so a filter or selection survives.
 */
@Component({
  selector: 'app-screen-page',
  imports: [SurfaceHostComponent, UiEmptyStateComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) {
      <ui-empty-state title="Couldn't load your data" [text]="data.error()" actionLabel="Try again" (action)="retry()" />
    } @else {
      <app-surface-host [surfaceId]="spec.id" [label]="spec.title">
        <ui-empty-state title="Loading" />
      </app-surface-host>
    }
  `,
})
export class ScreenPage implements OnInit {
  /** The route's `data.spec` (app.routes.ts). */
  protected readonly spec = inject(ActivatedRoute).snapshot.data['spec'] as ScreenSpec;
  protected readonly data = inject(DataModelService);
  protected readonly failed = signal(false);

  private readonly session = inject(SurfaceSessionService);
  private readonly actions = inject(ActionRouter);

  ngOnInit(): void {
    void this.build();
  }

  protected retry(): void {
    void this.data.load().then(() => this.build());
  }

  private async build(): Promise<void> {
    const spec = this.spec;
    if (this.session.state(spec.id)()) return; // already built: keep its state
    await this.data.ensureLoaded();
    if (!this.data.model()) {
      this.failed.set(true);
      return;
    }
    this.failed.set(false);
    if (this.session.state(spec.id)()) return;
    this.session.load(screenMessages(spec, this.data.current()));
    if (spec.onLoad) this.actions.dispatch({ name: spec.onLoad, surfaceId: spec.id, sourceComponentId: 'screen', context: {} });
  }
}
