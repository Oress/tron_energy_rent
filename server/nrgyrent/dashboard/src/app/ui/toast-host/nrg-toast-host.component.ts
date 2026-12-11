import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ToastService } from '../../core/services/toast.service';

@Component({
  selector: 'nrg-toast-host',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="nrg-toast-host" aria-live="polite">
      @for (msg of toast.messages(); track msg.id) {
        <div
          class="nrg-toast nrg-label-md"
          [class.nrg-toast--success]="msg.tone === 'success'"
          [class.nrg-toast--error]="msg.tone === 'error'"
        >
          {{ msg.text }}
        </div>
      }
    </div>
  `,
  styles: `
    .nrg-toast-host {
      position: fixed;
      bottom: calc(var(--nrg-bottom-nav-height) + 16px);
      left: 50%;
      transform: translateX(-50%);
      z-index: var(--nrg-z-toast);
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 8px;
      pointer-events: none;
    }

    @media (min-width: 768px) {
      .nrg-toast-host {
        bottom: 24px;
      }
    }

    .nrg-toast {
      padding: 8px 14px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-highest);
      border: 1px solid var(--nrg-border-strong);
      color: var(--nrg-on-surface);
      box-shadow: var(--nrg-shadow-md);
      white-space: nowrap;
    }

    .nrg-toast--success {
      border-color: var(--nrg-tertiary-border);
      color: var(--nrg-tertiary);
    }

    .nrg-toast--error {
      border-color: var(--nrg-secondary-border);
      color: var(--nrg-secondary);
    }
  `,
})
export class NrgToastHostComponent {
  readonly toast = inject(ToastService);
}
