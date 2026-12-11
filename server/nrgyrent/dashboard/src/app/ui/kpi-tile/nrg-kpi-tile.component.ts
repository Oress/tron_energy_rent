import { ChangeDetectionStrategy, Component, input } from '@angular/core';

@Component({
  selector: 'nrg-kpi-tile',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div
      class="nrg-kpi"
      [class.nrg-kpi--alert]="tone() === 'alert'"
      [class.nrg-kpi--compact]="compact()"
    >
      <div class="nrg-kpi__header">
        <span class="nrg-label-sm nrg-kpi__label nrg-truncate">{{ label() }}</span>
        @if (statusDot() === 'ok') {
          <span class="nrg-kpi__dot nrg-kpi__dot--ok"></span>
        } @else if (badgeText()) {
          <span class="nrg-kpi__badge" [class.nrg-kpi__badge--alert]="tone() === 'alert'">
            {{ badgeText() }}
          </span>
        }
      </div>

      <div
        class="nrg-kpi__value nrg-tabular"
        [class.nrg-text-profit]="valueTone() === 'profit'"
        [class.nrg-text-loss]="valueTone() === 'loss'"
        [class.nrg-text-primary]="valueTone() === 'primary'"
      >
        <span>{{ value() }}</span>
        @if (unit()) {
          <span class="nrg-kpi__unit">{{ unit() }}</span>
        }
      </div>

      @if (sublabel()) {
        <div class="nrg-label-sm nrg-kpi__sub nrg-truncate">{{ sublabel() }}</div>
      }
    </div>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }

    .nrg-kpi {
      display: flex;
      flex-direction: column;
      justify-content: space-between;
      gap: 6px;
      padding: 12px;
      border-radius: var(--nrg-radius-lg);
      background: var(--nrg-surface-low);
      border: 1px solid var(--nrg-border);
      min-width: 0;
      height: 100%;
      transition: border-color var(--nrg-motion-fast);
    }

    .nrg-kpi--compact {
      padding: 10px;
      background: var(--nrg-surface-container);
      border-color: var(--nrg-border-subtle);
      border-radius: var(--nrg-radius-md);
      gap: 4px;
    }

    .nrg-kpi--alert {
      border-color: var(--nrg-secondary-border);
    }

    .nrg-kpi__header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 6px;
      min-width: 0;
    }

    .nrg-kpi__label {
      color: var(--nrg-on-surface-variant);
    }

    .nrg-kpi__dot {
      width: 8px;
      height: 8px;
      border-radius: var(--nrg-radius-pill);
      flex-shrink: 0;
    }

    .nrg-kpi__dot--ok {
      background: var(--nrg-tertiary);
    }

    .nrg-kpi__badge {
      padding: 1px 6px;
      border-radius: var(--nrg-radius-xs);
      font-size: 10px;
      line-height: 14px;
      font-weight: 600;
      background: var(--nrg-primary-soft);
      border: 1px solid var(--nrg-primary-border);
      color: var(--nrg-primary);
      flex-shrink: 0;
    }

    .nrg-kpi__badge--alert {
      background: var(--nrg-secondary-soft);
      border-color: var(--nrg-secondary-border);
      color: var(--nrg-secondary);
    }

    .nrg-kpi__value {
      font-family: var(--nrg-font-mono);
      font-size: 14px;
      line-height: 20px;
      font-weight: 600;
      color: var(--nrg-on-surface);
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }

    .nrg-kpi__unit {
      margin-left: 4px;
      font-size: 11px;
      font-weight: 500;
      color: var(--nrg-on-surface-variant);
    }

    .nrg-text-profit .nrg-kpi__unit {
      color: rgba(78, 222, 163, 0.8);
    }

    .nrg-text-loss .nrg-kpi__unit {
      color: rgba(255, 179, 173, 0.85);
    }

    .nrg-kpi__sub {
      color: var(--nrg-outline);
    }
  `,
})
export class NrgKpiTileComponent {
  readonly label = input.required<string>();
  readonly value = input.required<string>();
  readonly unit = input<string>('');
  readonly sublabel = input<string>('');
  readonly badgeText = input<string>('');
  readonly statusDot = input<'none' | 'ok'>('none');
  readonly tone = input<'default' | 'alert'>('default');
  readonly valueTone = input<'default' | 'profit' | 'loss' | 'primary'>('default');
  readonly compact = input(false);
}
