import { ChangeDetectionStrategy, Component, input } from '@angular/core';

export type NrgBadgeTone = 'neutral' | 'primary' | 'success' | 'error' | 'warning';

@Component({
  selector: 'nrg-badge',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<ng-content />`,
  host: {
    class: 'nrg-badge',
    '[class.nrg-badge--neutral]': 'tone() === "neutral"',
    '[class.nrg-badge--primary]': 'tone() === "primary"',
    '[class.nrg-badge--success]': 'tone() === "success"',
    '[class.nrg-badge--error]': 'tone() === "error"',
    '[class.nrg-badge--warning]': 'tone() === "warning"',
    '[class.nrg-badge--mono]': 'mono()',
  },
  styles: `
    :host.nrg-badge {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 2px 8px;
      border-radius: var(--nrg-radius-md);
      font-family: var(--nrg-font-body);
      font-size: 11px;
      line-height: 15px;
      font-weight: 500;
      letter-spacing: 0.02em;
      white-space: nowrap;
      flex-shrink: 0;
      border: 1px solid var(--nrg-border);
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface-variant);
    }

    :host.nrg-badge--mono {
      font-family: var(--nrg-font-mono);
      font-variant-numeric: tabular-nums;
      letter-spacing: 0;
    }

    :host.nrg-badge--primary {
      background: var(--nrg-primary-soft);
      border-color: var(--nrg-primary-border);
      color: var(--nrg-primary);
    }

    :host.nrg-badge--success {
      background: var(--nrg-tertiary-soft);
      border-color: var(--nrg-tertiary-border);
      color: var(--nrg-tertiary);
    }

    :host.nrg-badge--error {
      background: var(--nrg-secondary-soft);
      border-color: var(--nrg-secondary-border);
      color: var(--nrg-secondary);
    }

    :host.nrg-badge--warning {
      background: var(--nrg-warning-soft);
      border-color: var(--nrg-warning-border);
      color: var(--nrg-warning);
    }
  `,
})
export class NrgBadgeComponent {
  readonly tone = input<NrgBadgeTone>('neutral');
  readonly mono = input(false);
}
