import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { ShortHashPipe } from '../../core/pipes/short-hash.pipe';
import { ToastService } from '../../core/services/toast.service';

@Component({
  selector: 'nrg-copy-chip',
  standalone: true,
  imports: [ShortHashPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (value(); as raw) {
      <span class="nrg-copy-group">
        <button
          type="button"
          class="nrg-copy-chip"
          [title]="raw"
          (click)="copy(raw, $event)"
        >
          <span class="nrg-mono-sm">{{ raw | shortHash: head() : tail() }}</span>
          <span class="material-symbols-outlined nrg-copy-chip__icon">content_copy</span>
        </button>
        @if (externalUrl()) {
          <a
            class="nrg-copy-link"
            [href]="externalUrl()"
            target="_blank"
            rel="noopener noreferrer"
            [title]="externalLabel()"
            (click)="$event.stopPropagation()"
          >
            @if (linkText()) {
              <span>{{ linkText() }}</span>
            } @else {
              <span class="material-symbols-outlined nrg-copy-chip__icon">open_in_new</span>
            }
          </a>
        }
      </span>
    } @else {
      <span class="nrg-mono-sm nrg-text-muted">—</span>
    }
  `,
  styles: `
    :host {
      display: inline-flex;
      max-width: 100%;
    }

    .nrg-copy-group {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      max-width: 100%;
    }

    .nrg-copy-chip {
      display: inline-flex;
      align-items: center;
      gap: 5px;
      padding: 3px 8px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-lowest);
      border: 1px solid var(--nrg-border);
      color: var(--nrg-on-surface);
      max-width: 100%;
      transition: border-color var(--nrg-motion-fast), transform var(--nrg-motion-fast);
    }

    .nrg-copy-chip:hover {
      border-color: var(--nrg-primary-container);
    }

    .nrg-copy-chip:active {
      transform: scale(0.97);
    }

    .nrg-copy-chip__icon {
      font-size: 14px;
      color: var(--nrg-on-surface-variant);
    }

    .nrg-copy-link {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      padding: 3px 6px;
      border-radius: var(--nrg-radius-sm);
      background: var(--nrg-surface-high);
      color: var(--nrg-primary);
      font-size: 11px;
      font-weight: 500;
      white-space: nowrap;
      transition: background-color var(--nrg-motion-fast);
    }

    .nrg-copy-link:hover {
      background: var(--nrg-surface-bright);
    }
  `,
})
export class NrgCopyChipComponent {
  private readonly toast = inject(ToastService);

  readonly value = input<string | null | undefined>(null);
  readonly head = input(4);
  readonly tail = input(4);
  readonly externalUrl = input<string | null>(null);
  readonly externalLabel = input('Открыть в Tronscan');
  readonly linkText = input<string | null>(null);
  readonly toastLabel = input('Скопировано в буфер');

  copy(text: string, event: MouseEvent): void {
    event.stopPropagation();
    if (navigator.clipboard) {
      navigator.clipboard.writeText(text).catch(() => {});
    }
    this.toast.show(this.toastLabel(), 'success');
  }
}
