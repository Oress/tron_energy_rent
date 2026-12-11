import { ChangeDetectionStrategy, Component, input } from '@angular/core';

@Component({
  selector: 'nrg-card',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<ng-content />`,
  host: {
    class: 'nrg-card',
    '[class.nrg-card--low]': 'surface() === "low"',
    '[class.nrg-card--container]': 'surface() === "container"',
    '[class.nrg-card--lowest]': 'surface() === "lowest"',
    '[class.nrg-card--alert]': 'tone() === "alert"',
    '[class.nrg-card--success]': 'tone() === "success"',
    '[class.nrg-card--interactive]': 'interactive()',
    '[class.nrg-card--pad-none]': 'padding() === "none"',
    '[class.nrg-card--pad-sm]': 'padding() === "sm"',
    '[class.nrg-card--pad-md]': 'padding() === "md"',
    '[class.nrg-card--pad-lg]': 'padding() === "lg"',
  },
  styles: `
    :host.nrg-card {
      display: block;
      border-radius: var(--nrg-radius-lg);
      border: 1px solid var(--nrg-border);
      background: var(--nrg-surface-low);
      overflow: hidden;
      min-width: 0;
      transition: border-color var(--nrg-motion-fast), background-color var(--nrg-motion-fast);
    }

    :host.nrg-card--container {
      background: var(--nrg-surface-container);
    }

    :host.nrg-card--lowest {
      background: var(--nrg-surface-lowest);
    }

    :host.nrg-card--alert {
      border-color: var(--nrg-secondary-border);
    }

    :host.nrg-card--success {
      border-color: var(--nrg-tertiary-border);
    }

    :host.nrg-card--interactive {
      cursor: pointer;
    }

    :host.nrg-card--interactive:hover {
      border-color: var(--nrg-primary-border);
    }

    :host.nrg-card--pad-none {
      padding: 0;
    }

    :host.nrg-card--pad-sm {
      padding: var(--nrg-space-2);
    }

    :host.nrg-card--pad-md {
      padding: var(--nrg-space-3);
    }

    :host.nrg-card--pad-lg {
      padding: var(--nrg-space-4);
    }
  `,
})
export class NrgCardComponent {
  readonly surface = input<'low' | 'container' | 'lowest'>('low');
  readonly tone = input<'default' | 'alert' | 'success'>('default');
  readonly padding = input<'none' | 'sm' | 'md' | 'lg'>('md');
  readonly interactive = input(false);
}
