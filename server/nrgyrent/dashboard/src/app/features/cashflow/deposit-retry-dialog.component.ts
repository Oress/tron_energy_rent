import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  computed,
  effect,
  input,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  DepositItem,
  DepositRetryProviderOption,
} from '../../core/models/dashboard.models';
import { TrxPipe } from '../../core/pipes/trx.pipe';
import { NrgBadgeComponent, NrgButtonComponent } from '../../ui';

@Component({
  selector: 'nrg-deposit-retry-dialog',
  standalone: true,
  imports: [FormsModule, TrxPipe, NrgBadgeComponent, NrgButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <dialog
      #dialogEl
      class="cf-retry-dialog"
      [attr.closedby]="submitting() ? 'none' : 'any'"
      aria-labelledby="cf-retry-dialog-title"
      (cancel)="onDialogCancel($event)"
      (close)="onDialogClose()"
      (pointerdown)="onPointerDown($event)"
      (pointerup)="onPointerUp($event)"
    >
      @if (deposit(); as d) {
        <header class="cf-dialog__header">
          <div class="cf-dialog__title-wrap">
            <h1 id="cf-retry-dialog-title" class="nrg-headline-sm cf-dialog__title">
              Перезапуск депозита #{{ d.id.toLocaleString('en-US') }}
            </h1>
            <span class="nrg-label-sm nrg-text-secondary">
              Повторный запуск обмена USDT с выбором провайдера
            </span>
          </div>
          <button
            type="button"
            class="cf-dialog__close"
            aria-label="Закрыть"
            [disabled]="submitting()"
            (click)="requestClose()"
          >
            <span class="material-symbols-outlined" aria-hidden="true">close</span>
          </button>
        </header>

        <form class="cf-dialog__form" (ngSubmit)="onSubmit()">
          <div class="cf-dialog__body nrg-no-scrollbar">
            <section class="cf-dialog__summary">
              <div class="cf-dialog__sum-row">
                <span class="nrg-label-sm nrg-text-secondary">Владелец</span>
                <span class="nrg-body-sm cf-dialog__strong nrg-truncate">{{ ownerLabel() }}</span>
              </div>
              <div class="cf-dialog__sum-row">
                <span class="nrg-label-sm nrg-text-secondary">Сумма депозита</span>
                <span class="nrg-mono-sm cf-dialog__strong">
                  {{ d.originalAmountSun | trx }} USDT
                </span>
              </div>
              <div class="cf-dialog__sum-row">
                <span class="nrg-label-sm nrg-text-secondary">Предыдущий провайдер</span>
                <nrg-badge [mono]="true">{{ d.exchangeProvider || 'Не выбран' }}</nrg-badge>
              </div>
              <div class="cf-dialog__sum-row">
                <span class="nrg-label-sm nrg-text-secondary">Текущий статус</span>
                <nrg-badge [tone]="statusTone(d.status)">{{ d.status || 'UNKNOWN' }}</nrg-badge>
              </div>
            </section>

            <fieldset class="cf-provider-fieldset">
              <legend class="nrg-label-md nrg-text-secondary cf-provider-legend">
                Провайдер для перезапуска
              </legend>

              @if (optionsLoading() && providers().length === 0) {
                <div class="cf-dialog__hint nrg-label-sm nrg-text-muted" role="status" aria-live="polite">
                  Загрузка доступных провайдеров...
                </div>
              } @else {
                <div class="cf-provider-list">
                  @for (p of providers(); track p.id) {
                    <div
                      class="cf-provider-option"
                      [class.cf-provider-option--selected]="selectedProvider() === p.id"
                      [class.cf-provider-option--disabled]="!p.configured || submitting()"
                    >
                      <input
                        type="radio"
                        class="cf-provider-radio"
                        name="retryProvider"
                        [id]="'cf-retry-provider-' + p.id"
                        [value]="p.id"
                        [checked]="selectedProvider() === p.id"
                        [disabled]="!p.configured || submitting()"
                        [attr.aria-describedby]="!p.configured ? 'cf-retry-unavail-' + p.id : null"
                        (change)="selectProvider(p.id)"
                      />
                      <label [for]="'cf-retry-provider-' + p.id" class="cf-provider-label">
                        <span class="cf-provider-label__top">
                          <span class="nrg-body-sm cf-dialog__strong">{{ p.label }}</span>
                          <span class="cf-provider-tags">
                            <nrg-badge [mono]="true">{{ p.id }}</nrg-badge>
                            @if (d.exchangeProvider === p.id) {
                              <nrg-badge tone="warning">Предыдущий</nrg-badge>
                            } @else if (p.configured && d.exchangeProvider) {
                              <nrg-badge tone="primary">Альтернатива</nrg-badge>
                            }
                            @if (defaultProvider() === p.id) {
                              <nrg-badge tone="neutral">По умолчанию</nrg-badge>
                            }
                          </span>
                        </span>
                        @if (!p.configured && p.unavailableReason) {
                          <span
                            [id]="'cf-retry-unavail-' + p.id"
                            class="nrg-label-sm cf-provider-unavail"
                          >
                            {{ p.unavailableReason }}
                          </span>
                        }
                      </label>
                    </div>
                  }
                </div>
              }
            </fieldset>

            <div class="cf-dialog__note">
              <span class="material-symbols-outlined cf-dialog__note-icon" aria-hidden="true">info</span>
              <span class="nrg-label-sm nrg-text-secondary">
                Предыдущие незавершённые данные заявки будут сброшены. Система создаст новую заявку у выбранного провайдера и арендует энергию для перевода USDT.
              </span>
            </div>

            @if (errorMessage(); as err) {
              <div class="cf-dialog__error" role="alert" aria-live="assertive">
                <span class="material-symbols-outlined cf-dialog__error-icon" aria-hidden="true">error</span>
                <span class="nrg-body-sm">{{ err }}</span>
              </div>
            }
          </div>

          <footer class="cf-dialog__footer">
            <nrg-button
              variant="secondary"
              [block]="true"
              [autofocus]="true"
              [disabled]="submitting()"
              (clicked)="requestClose()"
            >
              Отмена
            </nrg-button>
            <nrg-button
              type="submit"
              variant="primary"
              [block]="true"
              [loading]="submitting()"
              [disabled]="!canSubmit()"
            >
              {{ submitLabel() }}
            </nrg-button>
          </footer>
        </form>
      }
    </dialog>
  `,
  styles: `
    .cf-retry-dialog {
      width: min(500px, calc(100vw - 24px));
      max-height: 90dvh;
      padding: 0;
      margin: auto;
      border: 1px solid var(--nrg-border-strong);
      border-radius: var(--nrg-radius-xl);
      background: var(--nrg-surface-low);
      color: var(--nrg-on-surface);
      box-shadow: var(--nrg-shadow-xl);
      overflow: hidden;
    }

    .cf-retry-dialog[open] {
      display: flex;
      flex-direction: column;
    }

    .cf-retry-dialog:modal {
      overscroll-behavior: contain;
    }

    .cf-retry-dialog::backdrop {
      background: color-mix(in srgb, var(--nrg-surface-lowest) 78%, transparent);
      backdrop-filter: blur(4px);
      overflow: hidden;
      overscroll-behavior: contain;
    }

    .cf-dialog__header {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: 12px;
      padding: 16px;
      border-bottom: 1px solid var(--nrg-border);
    }

    .cf-dialog__title-wrap {
      display: flex;
      flex-direction: column;
      gap: 4px;
      min-width: 0;
    }

    .cf-dialog__title {
      margin: 0;
    }

    .cf-dialog__close {
      width: 34px;
      height: 34px;
      border-radius: var(--nrg-radius-md);
      border: 1px solid var(--nrg-border);
      background: var(--nrg-surface-container);
      color: var(--nrg-on-surface-variant);
      display: inline-flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
      transition: background-color var(--nrg-motion-fast), color var(--nrg-motion-fast);
    }

    .cf-dialog__close:hover:not(:disabled) {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
    }

    .cf-dialog__close:focus-visible {
      outline: 2px solid var(--nrg-primary);
      outline-offset: 2px;
    }

    .cf-dialog__close:disabled {
      opacity: 0.5;
      cursor: not-allowed;
    }

    .cf-dialog__form {
      display: flex;
      flex-direction: column;
      min-height: 0;
      flex: 1;
    }

    .cf-dialog__body {
      flex: 1;
      overflow-y: auto;
      padding: 16px;
      display: flex;
      flex-direction: column;
      gap: 16px;
    }

    .cf-dialog__summary {
      display: flex;
      flex-direction: column;
      gap: 8px;
      padding: 12px;
      border-radius: var(--nrg-radius-lg);
      background: var(--nrg-surface-lowest);
      border: 1px solid var(--nrg-border-subtle);
    }

    .cf-dialog__sum-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      min-width: 0;
    }

    .cf-dialog__strong {
      font-weight: 600;
    }

    .cf-provider-fieldset {
      border: none;
      margin: 0;
      padding: 0;
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    .cf-provider-legend {
      padding: 0;
      margin-bottom: 4px;
    }

    .cf-provider-list {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    .cf-provider-option {
      display: flex;
      align-items: flex-start;
      gap: 10px;
      min-height: 48px;
      padding: 10px 12px;
      border-radius: var(--nrg-radius-lg);
      border: 1px solid var(--nrg-border);
      background: var(--nrg-surface-container);
      transition:
        border-color var(--nrg-motion-fast),
        background-color var(--nrg-motion-fast);
    }

    .cf-provider-option:hover:not(.cf-provider-option--disabled) {
      background: var(--nrg-surface-high);
      border-color: var(--nrg-primary-border);
    }

    .cf-provider-option--selected {
      border-color: var(--nrg-primary-container);
      background: var(--nrg-primary-soft);
    }

    .cf-provider-option--disabled {
      opacity: 0.58;
    }

    .cf-provider-option:has(.cf-provider-radio:focus-visible) {
      outline: 2px solid var(--nrg-primary);
      outline-offset: 2px;
    }

    .cf-provider-radio {
      width: 18px;
      height: 18px;
      margin: 2px 0 0;
      accent-color: var(--nrg-primary-container);
      flex-shrink: 0;
      cursor: pointer;
    }

    .cf-provider-radio:disabled {
      cursor: not-allowed;
    }

    .cf-provider-label {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 4px;
      cursor: pointer;
    }

    .cf-provider-option--disabled .cf-provider-label {
      cursor: not-allowed;
    }

    .cf-provider-label__top {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 6px;
    }

    .cf-provider-tags {
      display: inline-flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 6px;
    }

    .cf-provider-unavail {
      color: var(--nrg-secondary);
    }

    .cf-dialog__hint {
      padding: 12px;
      text-align: center;
    }

    .cf-dialog__note {
      display: flex;
      align-items: flex-start;
      gap: 8px;
      padding: 10px 12px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-border-subtle);
    }

    .cf-dialog__note-icon {
      font-size: 18px;
      color: var(--nrg-primary);
      flex-shrink: 0;
    }

    .cf-dialog__error {
      display: flex;
      align-items: flex-start;
      gap: 8px;
      padding: 10px 12px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-secondary-soft);
      border: 1px solid var(--nrg-secondary-border);
      color: var(--nrg-secondary);
    }

    .cf-dialog__error-icon {
      font-size: 18px;
      flex-shrink: 0;
    }

    .cf-dialog__footer {
      display: grid;
      grid-template-columns: 1fr 1.4fr;
      gap: 10px;
      padding: 12px 16px;
      border-top: 1px solid var(--nrg-border);
      background: var(--nrg-surface-low);
    }
  `,
})
export class DepositRetryDialogComponent {
  readonly deposit = input<DepositItem | null>(null);
  readonly ownerLabel = input<string>('—');
  readonly providers = input<DepositRetryProviderOption[]>([]);
  readonly defaultProvider = input<string | null>(null);
  readonly optionsLoading = input(false);
  readonly submitting = input(false);
  readonly errorMessage = input<string | null>(null);

  readonly confirmed = output<{ depositId: number; provider: string }>();
  readonly closed = output<void>();

  readonly dialogRef = viewChild<ElementRef<HTMLDialogElement>>('dialogEl');
  readonly selectedProvider = signal<string>('');

  private pressedOutside = false;

  readonly selectedOption = computed(
    () => this.providers().find((p) => p.id === this.selectedProvider()) ?? null,
  );

  readonly canSubmit = computed(() => {
    const opt = this.selectedOption();
    return this.deposit() !== null && opt !== null && opt.configured && !this.submitting();
  });

  readonly submitLabel = computed(() => {
    const opt = this.selectedOption();
    return opt ? `Запустить через ${opt.label}` : 'Перезапустить';
  });

  constructor() {
    effect(() => {
      const d = this.deposit();
      const dialog = this.dialogRef()?.nativeElement;
      if (!dialog) return;

      if (d) {
        this.pickDefaultProvider(d, untracked(() => this.providers()));
        if (!dialog.open) {
          dialog.showModal();
        }
      } else if (dialog.open) {
        dialog.close();
      }
    });

    effect(() => {
      const d = this.deposit();
      const list = this.providers();
      if (!d || list.length === 0) return;
      const current = untracked(() => this.selectedProvider());
      const validCurrent = list.some((p) => p.id === current && p.configured);
      if (!validCurrent) {
        this.pickDefaultProvider(d, list);
      }
    });
  }

  selectProvider(providerId: string): void {
    this.selectedProvider.set(providerId);
  }

  statusTone(status: string | null): 'success' | 'error' | 'warning' | 'neutral' {
    if (!status || status === 'COMPLETED' || status === 'USDT_ORDER_COMPLETED') return 'success';
    if (status.includes('FAILED') || status.includes('REVIEW') || status.includes('DISABLED')) {
      return 'error';
    }
    return 'warning';
  }

  requestClose(): void {
    if (this.submitting()) return;
    const dialog = this.dialogRef()?.nativeElement;
    if (dialog?.open) {
      dialog.close();
    } else {
      this.closed.emit();
    }
  }

  onSubmit(): void {
    const d = this.deposit();
    const provider = this.selectedProvider();
    if (!d || !this.canSubmit() || !provider) return;
    this.confirmed.emit({ depositId: d.id, provider });
  }

  onDialogCancel(event: Event): void {
    if (this.submitting()) {
      event.preventDefault();
    }
  }

  onDialogClose(): void {
    const dialog = this.dialogRef()?.nativeElement;
    if (dialog) {
      dialog.returnValue = '';
    }
    this.pressedOutside = false;
    this.closed.emit();
  }

  // Fallback for browsers without native <dialog closedby="any"> support (e.g. Safari)
  onPointerDown(event: PointerEvent): void {
    if (this.submitting() || this.supportsNativeClosedBy()) {
      this.pressedOutside = false;
      return;
    }
    const dialog = this.dialogRef()?.nativeElement;
    this.pressedOutside = dialog ? this.isOutsideDialog(event, dialog) : false;
  }

  onPointerUp(event: PointerEvent): void {
    if (this.submitting() || this.supportsNativeClosedBy()) {
      this.pressedOutside = false;
      return;
    }
    const dialog = this.dialogRef()?.nativeElement;
    if (this.pressedOutside && dialog?.open && this.isOutsideDialog(event, dialog)) {
      dialog.close();
    }
    this.pressedOutside = false;
  }

  private pickDefaultProvider(deposit: DepositItem, list: DepositRetryProviderOption[]): void {
    const configured = list.filter((p) => p.configured);
    if (configured.length === 0) {
      this.selectedProvider.set('');
      return;
    }
    // Prefer an alternative configured provider when retrying a deposit that failed on a specific provider.
    const alternative = deposit.exchangeProvider
      ? configured.find((p) => p.id !== deposit.exchangeProvider)
      : undefined;
    const chosen = alternative ?? configured[0];
    this.selectedProvider.set(chosen.id);
  }

  private supportsNativeClosedBy(): boolean {
    return typeof HTMLDialogElement !== 'undefined' && 'closedBy' in HTMLDialogElement.prototype;
  }

  private isOutsideDialog(event: PointerEvent, dialog: HTMLDialogElement): boolean {
    const r = dialog.getBoundingClientRect();
    return (
      event.clientX < r.left ||
      event.clientX > r.right ||
      event.clientY < r.top ||
      event.clientY > r.bottom
    );
  }
}
