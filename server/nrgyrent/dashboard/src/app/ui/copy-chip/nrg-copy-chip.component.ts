import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  input,
  signal,
} from '@angular/core';
import { ShortHashPipe } from '../../core/pipes/short-hash.pipe';
import { ClipboardService } from '../../core/services/clipboard.service';
import { ToastService } from '../../core/services/toast.service';

@Component({
  selector: 'nrg-copy-chip',
  standalone: true,
  imports: [ShortHashPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (value(); as raw) {
      <span class="nrg-copy-group" (click)="$event.stopPropagation()">
        <button
          type="button"
          class="nrg-copy-chip"
          [title]="raw"
          aria-description="Скопировать"
          [attr.data-copied]="copyState() === 'copied' ? '' : null"
          [attr.data-failed]="copyState() === 'failed' ? '' : null"
          (click)="copy(raw, $event)"
        >
          <span class="nrg-mono-sm">{{ raw | shortHash: head() : tail() }}</span>
          <span class="material-symbols-outlined nrg-copy-chip__icon" aria-hidden="true">
            {{
              copyState() === 'copied'
                ? 'check'
                : copyState() === 'failed'
                  ? 'error_outline'
                  : 'content_copy'
            }}
          </span>
        </button>
        @if (externalUrl()) {
          <a
            class="nrg-copy-link"
            [href]="externalUrl()"
            target="_blank"
            rel="noopener noreferrer"
            [title]="externalLabel()"
            [attr.aria-label]="linkText() ? null : externalLabel()"
            (click)="$event.stopPropagation()"
          >
            @if (linkText()) {
              <span>{{ linkText() }}</span>
            } @else {
              <span class="material-symbols-outlined nrg-copy-chip__icon" aria-hidden="true">
                open_in_new
              </span>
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
      min-inline-size: 26px;
      min-block-size: 26px;
      padding: 3px 8px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-lowest);
      border: 1px solid var(--nrg-border);
      color: var(--nrg-on-surface);
      max-width: 100%;
      transition:
        border-color var(--nrg-motion-fast),
        color var(--nrg-motion-fast),
        transform var(--nrg-motion-fast);
    }

    .nrg-copy-chip:hover {
      border-color: var(--nrg-primary-container);
    }

    .nrg-copy-chip:focus-visible {
      outline: 2px solid var(--nrg-primary);
      outline-offset: 2px;
    }

    .nrg-copy-chip:active {
      transform: scale(0.97);
    }

    .nrg-copy-chip[data-copied] {
      border-color: var(--nrg-tertiary-border);
    }

    .nrg-copy-chip[data-copied] .nrg-copy-chip__icon {
      color: var(--nrg-tertiary);
    }

    .nrg-copy-chip[data-failed] {
      border-color: var(--nrg-secondary-border);
    }

    .nrg-copy-chip[data-failed] .nrg-copy-chip__icon {
      color: var(--nrg-secondary);
    }

    @media (prefers-reduced-motion: reduce) {
      .nrg-copy-chip {
        transition:
          border-color var(--nrg-motion-fast),
          color var(--nrg-motion-fast);
      }

      .nrg-copy-chip:active {
        transform: none;
      }
    }

    .nrg-copy-chip__icon {
      font-size: 14px;
      color: var(--nrg-on-surface-variant);
      transition: color var(--nrg-motion-fast);
    }

    .nrg-copy-link {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      min-inline-size: 26px;
      min-block-size: 26px;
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

    .nrg-copy-link:focus-visible {
      outline: 2px solid var(--nrg-primary);
      outline-offset: 2px;
    }
  `,
})
export class NrgCopyChipComponent {
  private readonly clipboard = inject(ClipboardService);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);

  readonly value = input<string | null | undefined>(null);
  readonly head = input(4);
  readonly tail = input(4);
  readonly externalUrl = input<string | null>(null);
  readonly externalLabel = input('Открыть в Tronscan');
  readonly linkText = input<string | null>(null);
  readonly toastLabel = input('Скопировано в буфер');

  readonly copyState = signal<'idle' | 'copied' | 'failed'>('idle');
  private resetTimer: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    this.destroyRef.onDestroy(() => {
      if (this.resetTimer) {
        clearTimeout(this.resetTimer);
      }
    });
  }

  async copy(text: string, event: MouseEvent): Promise<void> {
    event.stopPropagation();
    const ok = await this.clipboard.copy(text);

    if (this.resetTimer) {
      clearTimeout(this.resetTimer);
    }
    this.copyState.set(ok ? 'copied' : 'failed');
    this.resetTimer = setTimeout(() => {
      this.copyState.set('idle');
      this.resetTimer = null;
    }, 1800);

    if (ok) {
      this.toast.show(this.toastLabel(), 'success');
    } else {
      this.toast.show('Не удалось скопировать', 'error');
    }
  }
}
