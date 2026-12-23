import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

@Component({
  selector: 'nrg-button',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button
      [type]="type()"
      [disabled]="disabled() || loading()"
      [attr.autofocus]="autofocus() ? '' : null"
      [attr.aria-label]="ariaLabel() || null"
      [attr.title]="title() || null"
      class="nrg-btn"
      [class.nrg-btn--primary]="variant() === 'primary'"
      [class.nrg-btn--secondary]="variant() === 'secondary'"
      [class.nrg-btn--ghost]="variant() === 'ghost'"
      [class.nrg-btn--icon]="variant() === 'icon'"
      [class.nrg-btn--sm]="size() === 'sm'"
      [class.nrg-btn--md]="size() === 'md'"
      [class.nrg-btn--lg]="size() === 'lg'"
      [class.nrg-btn--block]="block()"
      (click)="clicked.emit($event)"
    >
      @if (loading()) {
        <span class="nrg-btn__spinner" aria-hidden="true"></span>
      }
      <ng-content />
    </button>
  `,
  styles: `
    :host {
      display: inline-flex;
    }

    .nrg-btn {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      gap: 6px;
      border-radius: var(--nrg-radius-md);
      font-family: var(--nrg-font-body);
      font-weight: 600;
      white-space: nowrap;
      border: 1px solid transparent;
      transition:
        background-color var(--nrg-motion-fast),
        border-color var(--nrg-motion-fast),
        color var(--nrg-motion-fast),
        transform var(--nrg-motion-fast),
        opacity var(--nrg-motion-fast);
    }

    .nrg-btn:active:not(:disabled) {
      transform: scale(0.97);
    }

    .nrg-btn:disabled {
      opacity: 0.5;
      cursor: not-allowed;
    }

    .nrg-btn--sm {
      height: 30px;
      padding: 0 10px;
      font-size: 12px;
    }

    .nrg-btn--md {
      height: 36px;
      padding: 0 14px;
      font-size: 13px;
    }

    .nrg-btn--lg {
      height: 42px;
      padding: 0 18px;
      font-size: 14px;
    }

    .nrg-btn--icon {
      width: 34px;
      height: 34px;
      padding: 0;
      background: var(--nrg-surface-container);
      border-color: var(--nrg-border);
      color: var(--nrg-on-surface-variant);
    }

    .nrg-btn--icon:hover:not(:disabled) {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
      border-color: var(--nrg-primary-border);
    }

    .nrg-btn--primary {
      background: var(--nrg-primary-container);
      color: var(--nrg-on-primary-fixed);
    }

    .nrg-btn--primary:hover:not(:disabled) {
      background: var(--nrg-primary);
    }

    .nrg-btn--secondary {
      background: var(--nrg-surface-container);
      border-color: var(--nrg-border);
      color: var(--nrg-on-surface);
    }

    .nrg-btn--secondary:hover:not(:disabled) {
      background: var(--nrg-surface-high);
      border-color: var(--nrg-primary-border);
    }

    .nrg-btn--ghost {
      background: transparent;
      color: var(--nrg-on-surface-variant);
    }

    .nrg-btn--ghost:hover:not(:disabled) {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
    }

    .nrg-btn--block {
      width: 100%;
    }

    .nrg-btn__spinner {
      width: 14px;
      height: 14px;
      border-radius: 9999px;
      border: 2px solid currentColor;
      border-top-color: transparent;
      animation: nrg-spin 0.7s linear infinite;
    }

    @keyframes nrg-spin {
      to {
        transform: rotate(360deg);
      }
    }
  `,
})
export class NrgButtonComponent {
  readonly variant = input<'primary' | 'secondary' | 'ghost' | 'icon'>('secondary');
  readonly size = input<'sm' | 'md' | 'lg'>('md');
  readonly type = input<'button' | 'submit'>('button');
  readonly disabled = input(false);
  readonly loading = input(false);
  readonly block = input(false);
  readonly autofocus = input(false);
  readonly ariaLabel = input<string | null>(null);
  readonly title = input<string | null>(null);
  readonly clicked = output<MouseEvent>();
}
