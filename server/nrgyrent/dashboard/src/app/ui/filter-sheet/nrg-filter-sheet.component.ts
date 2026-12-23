import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Subscription } from 'rxjs';
import {
  BalanceTypeFilter,
  FilterOption,
  GlobalFilterCriteria,
  PeriodPreset,
  ProviderFilter,
} from '../../core/models/dashboard.models';
import { ClipboardService } from '../../core/services/clipboard.service';
import { DashboardApiService } from '../../core/services/dashboard-api.service';
import {
  computePresetRange,
  DEFAULT_PERIOD_PRESET,
  FilterStateService,
} from '../../core/services/filter-state.service';
import { ToastService } from '../../core/services/toast.service';
import { NrgBadgeComponent } from '../badge/nrg-badge.component';
import { NrgButtonComponent } from '../button/nrg-button.component';

@Component({
  selector: 'nrg-filter-sheet',
  standalone: true,
  imports: [FormsModule, NrgBadgeComponent, NrgButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (filterState.sheetOpen()) {
      <div class="nrg-sheet-backdrop" (click)="filterState.closeSheet()">
        <div
          class="nrg-sheet"
          role="dialog"
          aria-modal="true"
          aria-label="Фильтры и быстрый поиск"
          (click)="$event.stopPropagation()"
        >
          <div class="nrg-sheet__handle"><div></div></div>

          <header class="nrg-sheet__header">
            <h2 class="nrg-headline-sm nrg-sheet__title">Фильтры и быстрый поиск</h2>
            <button type="button" class="nrg-sheet__reset nrg-label-md" (click)="resetDraft()">
              Сбросить всё
            </button>
          </header>

          <div class="nrg-sheet__body nrg-no-scrollbar">
            <!-- 1. Instant Order Lookup -->
            <section class="nrg-sheet__section">
              <div class="nrg-sheet__sec-head">
                <label class="nrg-label-md nrg-text-secondary" for="nrg-quick-order">
                  Быстрый переход к заказу
                </label>
                <span class="nrg-mono-sm nrg-text-muted">ID / Serial / TxID</span>
              </div>
              <div class="nrg-quick-row">
                <div class="nrg-quick-input-wrap">
                  <input
                    id="nrg-quick-order"
                    name="orderLookup"
                    type="text"
                    class="nrg-input nrg-input-mono nrg-quick-input"
                    placeholder="№ Заказа itrx.io (3bfa8a51...)"
                    autocomplete="off"
                    autocorrect="off"
                    autocapitalize="none"
                    spellcheck="false"
                    enterkeyhint="search"
                    [ngModel]="orderLookup()"
                    (ngModelChange)="orderLookup.set($event)"
                    (keydown.enter)="onQuickOrderEnter($event)"
                  />
                  <button
                    type="button"
                    class="nrg-paste-btn"
                    title="Вставить из буфера"
                    (click)="pasteLookup()"
                  >
                    <span class="material-symbols-outlined">content_paste</span>
                  </button>
                </div>
                <nrg-button variant="secondary" (clicked)="goInspect()">Найти</nrg-button>
              </div>
            </section>

            <!-- 2. Period Selector -->
            <section class="nrg-sheet__section">
              <span class="nrg-label-md nrg-text-secondary">Период • Дата от / Дата до</span>
              <div class="nrg-chip-row">
                @for (p of periodPresets; track p.id) {
                  <button
                    type="button"
                    class="nrg-filter-chip nrg-label-sm"
                    [class.nrg-filter-chip--active]="draft().preset === p.id"
                    (click)="selectPreset(p.id)"
                  >
                    {{ p.label }}
                  </button>
                }
              </div>

              <div class="nrg-date-grid">
                <div class="nrg-field">
                  <label class="nrg-label-sm nrg-text-muted" for="nrg-date-from">Дата от</label>
                  <input
                    id="nrg-date-from"
                    name="fromLocal"
                    type="datetime-local"
                    class="nrg-input nrg-input-mono"
                    [ngModel]="draft().fromLocal"
                    (ngModelChange)="onDateChange('fromLocal', $event)"
                  />
                </div>
                <div class="nrg-field">
                  <label class="nrg-label-sm nrg-text-muted" for="nrg-date-to">Дата до</label>
                  <input
                    id="nrg-date-to"
                    name="toLocal"
                    type="datetime-local"
                    class="nrg-input nrg-input-mono"
                    [ngModel]="draft().toLocal"
                    (ngModelChange)="onDateChange('toLocal', $event)"
                  />
                </div>
              </div>
            </section>

            <!-- 3. Login / Group Combobox & First Name -->
            <section class="nrg-sheet__section">
              <div class="nrg-sheet__sec-head">
                <span class="nrg-label-md nrg-text-secondary">Логин / Группа и Имя</span>
                <span class="nrg-label-sm nrg-text-primary">
                  Выбрано: {{ draft().loginsOrGroups.length }}
                </span>
              </div>

              <div class="nrg-combobox">
                <div class="nrg-combobox__search">
                  <span class="material-symbols-outlined nrg-combobox__icon">search</span>
                  <input
                    id="nrg-user-search"
                    name="userSearch"
                    type="search"
                    class="nrg-combobox__input"
                    placeholder="Поиск по @логину или группе..."
                    aria-label="Поиск по логину или группе"
                    autocomplete="off"
                    autocorrect="off"
                    autocapitalize="none"
                    spellcheck="false"
                    enterkeyhint="search"
                    [ngModel]="userQuery()"
                    (ngModelChange)="onUserQueryChange($event)"
                  />
                </div>
                <div class="nrg-combobox__list nrg-no-scrollbar">
                  @for (opt of filteredOptions(); track opt.value + (opt.balanceType ?? 'RESTORED')) {
                    <label class="nrg-combobox__item">
                      <span class="nrg-combobox__left">
                        <input
                          type="checkbox"
                          name="loginOrGroup"
                          class="nrg-checkbox"
                          [checked]="isSelected(opt.value)"
                          (change)="toggleLogin(opt.value)"
                        />
                        <span class="nrg-mono-sm nrg-truncate">{{ opt.displayName }}</span>
                      </span>
                      @if (opt.balanceType) {
                        <nrg-badge [tone]="opt.balanceType === 'GROUP' ? 'success' : 'primary'">
                          {{ opt.balanceType === 'GROUP' ? 'Групповой' : 'Личный' }}
                        </nrg-badge>
                      } @else {
                        <nrg-badge tone="neutral">Выбран</nrg-badge>
                      }
                    </label>
                  } @empty {
                    <div class="nrg-combobox__empty nrg-label-sm nrg-text-muted" role="status" aria-live="polite">
                      {{ optionsLoading() ? 'Поиск...' : 'Совпадений не найдено' }}
                    </div>
                  }
                </div>
              </div>

              <div class="nrg-field">
                <label class="nrg-label-sm nrg-text-muted" for="nrg-first-name">
                  Имя пользователя
                </label>
                <input
                  id="nrg-first-name"
                  name="firstName"
                  type="text"
                  class="nrg-input"
                  placeholder="Например: Тимур, Артур, Kassa Depozitov..."
                  [ngModel]="draft().firstName"
                  (ngModelChange)="updateDraft({ firstName: $event })"
                />
              </div>
            </section>

            <!-- 4. Balance Type & Provider -->
            <section class="nrg-sheet__section">
              <span class="nrg-label-md nrg-text-secondary">Тип баланса</span>
              <div class="nrg-chip-row">
                @for (bt of balanceTypes; track bt.id) {
                  <button
                    type="button"
                    class="nrg-filter-chip nrg-label-sm"
                    [class.nrg-filter-chip--active]="draft().balanceType === bt.id"
                    (click)="updateDraft({ balanceType: bt.id })"
                  >
                    {{ bt.label }}
                  </button>
                }
              </div>

              <span class="nrg-label-md nrg-text-secondary nrg-mt-sm">Провайдер</span>
              <div class="nrg-chip-row">
                @for (pv of providers; track pv.id) {
                  <button
                    type="button"
                    class="nrg-filter-chip"
                    [class.nrg-mono-sm]="pv.id !== ''"
                    [class.nrg-label-sm]="pv.id === ''"
                    [class.nrg-filter-chip--active]="draft().provider === pv.id"
                    (click)="updateDraft({ provider: pv.id })"
                  >
                    {{ pv.label }}
                  </button>
                }
              </div>
            </section>
          </div>

          <footer class="nrg-sheet__footer">
            <nrg-button variant="secondary" [block]="true" (clicked)="filterState.closeSheet()">
              Отмена
            </nrg-button>
            <nrg-button variant="primary" [block]="true" (clicked)="applyDraft()">
              Применить фильтры ({{ draftActiveCount() }})
            </nrg-button>
          </footer>
        </div>
      </div>
    }
  `,
  styles: `
    .nrg-sheet-backdrop {
      position: fixed;
      inset: 0;
      z-index: var(--nrg-z-sheet);
      background: rgba(10, 14, 22, 0.78);
      backdrop-filter: blur(4px);
      display: flex;
      align-items: flex-end;
      justify-content: center;
    }

    @media (min-width: 768px) {
      .nrg-sheet-backdrop {
        align-items: center;
        padding: 24px;
      }
    }

    .nrg-sheet {
      width: 100%;
      max-width: 520px;
      max-height: 90dvh;
      display: flex;
      flex-direction: column;
      background: var(--nrg-surface-low);
      border: 1px solid var(--nrg-border-strong);
      border-bottom: none;
      border-radius: var(--nrg-radius-xl) var(--nrg-radius-xl) 0 0;
      box-shadow: var(--nrg-shadow-xl);
      overflow: hidden;
    }

    @media (min-width: 768px) {
      .nrg-sheet {
        border-bottom: 1px solid var(--nrg-border-strong);
        border-radius: var(--nrg-radius-xl);
        max-height: 85dvh;
      }
    }

    .nrg-sheet__handle {
      display: flex;
      justify-content: center;
      padding: 10px 0 4px;
    }

    .nrg-sheet__handle > div {
      width: 36px;
      height: 4px;
      border-radius: var(--nrg-radius-pill);
      background: var(--nrg-outline-variant);
    }

    @media (min-width: 768px) {
      .nrg-sheet__handle {
        display: none;
      }
    }

    .nrg-sheet__header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      padding: 12px 16px;
      border-bottom: 1px solid var(--nrg-border);
    }

    .nrg-sheet__title {
      margin: 0;
    }

    .nrg-sheet__reset {
      background: none;
      border: none;
      color: var(--nrg-primary);
      padding: 4px 6px;
    }

    .nrg-sheet__reset:hover {
      text-decoration: underline;
    }

    .nrg-sheet__body {
      flex: 1;
      overflow-y: auto;
      padding: 16px;
      display: flex;
      flex-direction: column;
      gap: 20px;
    }

    .nrg-sheet__section {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .nrg-sheet__sec-head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }

    .nrg-quick-row {
      display: flex;
      align-items: center;
      gap: 8px;
    }

    .nrg-quick-input-wrap {
      position: relative;
      flex: 1;
      min-width: 0;
    }

    .nrg-quick-input {
      padding-right: 36px;
    }

    .nrg-paste-btn {
      position: absolute;
      right: 4px;
      top: 50%;
      transform: translateY(-50%);
      width: 28px;
      height: 28px;
      border: none;
      border-radius: var(--nrg-radius-sm);
      background: transparent;
      color: var(--nrg-on-surface-variant);
      display: flex;
      align-items: center;
      justify-content: center;
    }

    .nrg-paste-btn:hover {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
    }

    .nrg-chip-row {
      display: flex;
      flex-wrap: wrap;
      gap: 8px;
    }

    .nrg-filter-chip {
      height: 30px;
      padding: 0 12px;
      border-radius: var(--nrg-radius-md);
      border: 1px solid var(--nrg-border);
      background: var(--nrg-surface-container);
      color: var(--nrg-on-surface-variant);
      transition: all var(--nrg-motion-fast);
    }

    .nrg-filter-chip:hover {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
    }

    .nrg-filter-chip--active {
      border-color: var(--nrg-primary-container);
      background: var(--nrg-primary-soft);
      color: var(--nrg-primary);
      font-weight: 600;
    }

    .nrg-date-grid {
      display: grid;
      grid-template-columns: 1fr;
      gap: 10px;
    }

    @media (min-width: 520px) {
      .nrg-date-grid {
        grid-template-columns: 1fr 1fr;
      }
    }

    .nrg-field {
      display: flex;
      flex-direction: column;
      gap: 4px;
      min-width: 0;
    }

    .nrg-combobox {
      border-radius: var(--nrg-radius-lg);
      background: var(--nrg-surface-lowest);
      border: 1px solid var(--nrg-border);
      overflow: hidden;
    }

    .nrg-combobox__search {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 0 12px;
      min-height: var(--nrg-input-min-height);
      border-bottom: 1px solid var(--nrg-border);
    }

    .nrg-combobox__icon {
      font-size: 16px;
      color: var(--nrg-outline);
    }

    .nrg-combobox__input {
      flex: 1;
      min-width: 0;
      border: none;
      background: transparent;
      outline: none;
      font-size: var(--nrg-input-font-size);
      color: var(--nrg-on-surface);
    }

    .nrg-combobox__list {
      max-height: 176px;
      overflow-y: auto;
    }

    .nrg-combobox__item {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      padding: 9px 12px;
      border-bottom: 1px solid var(--nrg-border-subtle);
      cursor: pointer;
    }

    .nrg-combobox__item:last-child {
      border-bottom: none;
    }

    .nrg-combobox__item:hover {
      background: rgba(38, 42, 51, 0.55);
    }

    .nrg-combobox__left {
      display: flex;
      align-items: center;
      gap: 8px;
      min-width: 0;
    }

    .nrg-checkbox {
      width: 15px;
      height: 15px;
      accent-color: var(--nrg-primary-container);
      flex-shrink: 0;
    }

    .nrg-combobox__empty {
      padding: 16px;
      text-align: center;
    }

    .nrg-mt-sm {
      margin-top: 6px;
    }

    .nrg-sheet__footer {
      display: grid;
      grid-template-columns: 1fr 1.5fr;
      gap: 10px;
      padding: 12px 16px;
      border-top: 1px solid var(--nrg-border);
      background: var(--nrg-surface-low);
    }
  `,
})
export class NrgFilterSheetComponent {
  readonly filterState = inject(FilterStateService);
  private readonly api = inject(DashboardApiService);
  private readonly clipboard = inject(ClipboardService);
  private readonly toast = inject(ToastService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly orderLookup = signal('');
  readonly userQuery = signal('');
  readonly baseOptions = signal<FilterOption[]>([]);
  readonly remoteOptions = signal<FilterOption[]>([]);
  readonly optionsLoading = signal(false);
  readonly draft = signal<GlobalFilterCriteria>(this.filterState.criteria());

  readonly periodPresets: { id: PeriodPreset; label: string }[] = [
    { id: 'today', label: 'Сегодня' },
    { id: 'yesterday', label: 'Вчера' },
    { id: '7d', label: '7 дней' },
    { id: '30d', label: '30 дней' },
    { id: 'this_month', label: 'Этот месяц' },
    { id: 'last_month', label: 'Прошлый месяц' },
    { id: 'all', label: 'Весь период' },
  ];

  readonly balanceTypes: { id: BalanceTypeFilter; label: string }[] = [
    { id: '', label: 'Все' },
    { id: 'INDIVIDUAL', label: 'Личный' },
    { id: 'GROUP', label: 'Групповой' },
  ];

  readonly providers: { id: ProviderFilter; label: string }[] = [
    { id: '', label: 'Все' },
    { id: 'NETTS', label: 'NETTS' },
    { id: 'ITRX', label: 'ITRX' },
    { id: 'TRXX', label: 'TRXX' },
    { id: 'CATFEE', label: 'CATFEE' },
  ];

  private readonly knownOptions = new Map<string, FilterOption>();
  private searchDebounce: ReturnType<typeof setTimeout> | null = null;
  private searchSub: Subscription | null = null;
  private initialLoadSub: Subscription | null = null;
  private optionsLoaded = false;

  readonly filteredOptions = computed(() => {
    const rawQ = this.userQuery().trim().toLowerCase();
    const q = rawQ.replace(/^@+/, '');
    type FilterSheetOption = Omit<FilterOption, 'balanceType'> & {
      balanceType: FilterOption['balanceType'] | null;
    };
    const merged = new Map<string, FilterSheetOption>();

    for (const opt of this.baseOptions()) {
      merged.set(`${opt.value}|${opt.balanceType}`, opt);
    }
    for (const opt of this.remoteOptions()) {
      merged.set(`${opt.value}|${opt.balanceType}`, opt);
    }
    if (!q) {
      for (const selectedVal of this.draft().loginsOrGroups) {
        let foundInMerged = false;
        for (const opt of merged.values()) {
          if (opt.value === selectedVal) {
            foundInMerged = true;
            break;
          }
        }
        if (!foundInMerged) {
          for (const opt of this.knownOptions.values()) {
            if (opt.value === selectedVal) {
              merged.set(`${opt.value}|${opt.balanceType}`, opt);
              foundInMerged = true;
            }
          }
        }
        if (!foundInMerged) {
          merged.set(`${selectedVal}|RESTORED`, {
            value: selectedVal,
            displayName: selectedVal,
            firstName: null,
            balanceType: null,
          });
        }
      }
      return Array.from(merged.values());
    }

    return Array.from(merged.values()).filter(
      (o) =>
        o.displayName.toLowerCase().includes(rawQ) ||
        o.displayName.toLowerCase().includes(q) ||
        o.value.toLowerCase().includes(q) ||
        (o.firstName ?? '').toLowerCase().includes(q),
    );
  });

  readonly draftActiveCount = computed(() => {
    const c = this.draft();
    let count = 0;
    if (c.preset !== DEFAULT_PERIOD_PRESET) count++;
    count += c.loginsOrGroups.length;
    if (c.firstName.trim()) count++;
    if (c.balanceType) count++;
    if (c.provider) count++;
    return count;
  });

  constructor() {
    this.destroyRef.onDestroy(() => {
      if (this.searchDebounce) clearTimeout(this.searchDebounce);
      this.searchSub?.unsubscribe();
      this.initialLoadSub?.unsubscribe();
    });

    effect(() => {
      if (this.filterState.sheetOpen()) {
        const curr = this.filterState.criteria();
        this.draft.set({ ...curr, loginsOrGroups: [...curr.loginsOrGroups] });
        if (!this.optionsLoaded) {
          this.optionsLoaded = true;
          this.optionsLoading.set(true);
          this.initialLoadSub = this.api.getFilterOptions('', 500).subscribe({
            next: (opts) => {
              this.rememberOptions(opts);
              this.baseOptions.set(opts);
              this.optionsLoading.set(false);
            },
            error: () => {
              this.optionsLoaded = false;
              this.optionsLoading.set(false);
            },
          });
        }
      }
    });
  }

  onUserQueryChange(val: string): void {
    this.userQuery.set(val);
    if (this.searchDebounce) {
      clearTimeout(this.searchDebounce);
      this.searchDebounce = null;
    }
    this.searchSub?.unsubscribe();
    this.searchSub = null;

    const trimmed = val.trim();
    if (!trimmed) {
      this.remoteOptions.set([]);
      this.optionsLoading.set(false);
      return;
    }

    this.optionsLoading.set(true);
    this.searchDebounce = setTimeout(() => {
      this.searchSub = this.api.getFilterOptions(trimmed, 100).subscribe({
        next: (opts) => {
          this.rememberOptions(opts);
          this.remoteOptions.set(opts);
          this.optionsLoading.set(false);
        },
        error: () => {
          this.optionsLoading.set(false);
        },
      });
    }, 200);
  }

  onQuickOrderEnter(event: Event): void {
    if ((event as KeyboardEvent).isComposing) {
      return;
    }
    this.goInspect();
  }

  selectPreset(preset: PeriodPreset): void {
    const range = computePresetRange(preset);
    this.updateDraft({ preset, fromLocal: range.fromLocal, toLocal: range.toLocal });
  }

  onDateChange(field: 'fromLocal' | 'toLocal', val: string): void {
    this.updateDraft({ [field]: val, preset: 'custom' });
  }

  isSelected(val: string): boolean {
    return this.draft().loginsOrGroups.includes(val);
  }

  toggleLogin(val: string): void {
    this.draft.update((curr) => {
      const exists = curr.loginsOrGroups.includes(val);
      return {
        ...curr,
        loginsOrGroups: exists
          ? curr.loginsOrGroups.filter((v) => v !== val)
          : [...curr.loginsOrGroups, val],
      };
    });
  }

  updateDraft(patch: Partial<GlobalFilterCriteria>): void {
    this.draft.update((curr) => ({ ...curr, ...patch }));
  }

  resetDraft(): void {
    const range = computePresetRange(DEFAULT_PERIOD_PRESET);
    this.orderLookup.set('');
    this.onUserQueryChange('');
    this.draft.set({
      preset: DEFAULT_PERIOD_PRESET,
      fromLocal: range.fromLocal,
      toLocal: range.toLocal,
      loginsOrGroups: [],
      firstName: '',
      balanceType: '',
      provider: '',
    });
  }

  private rememberOptions(opts: FilterOption[]): void {
    for (const opt of opts) {
      this.knownOptions.set(`${opt.value}|${opt.balanceType}`, opt);
    }
  }

  applyDraft(): void {
    this.filterState.apply(this.draft());
  }

  async pasteLookup(): Promise<void> {
    const text = await this.clipboard.readText();
    if (text === null) {
      this.toast.show('Вставьте вручную (Ctrl+V / ⌘V)', 'default');
      return;
    }
    const trimmed = text.trim();
    if (!trimmed) {
      this.toast.show('Буфер обмена пуст', 'default');
      return;
    }
    this.orderLookup.set(trimmed);
  }

  goInspect(): void {
    const q = this.orderLookup().trim();
    this.filterState.closeSheet();
    if (q) {
      void this.router.navigate(['/orders/inspect'], { queryParams: { q } });
    } else {
      void this.router.navigate(['/orders/inspect']);
    }
  }
}
