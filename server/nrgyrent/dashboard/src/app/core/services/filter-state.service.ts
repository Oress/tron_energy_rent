import { Injectable, computed, signal } from '@angular/core';
import {
  BalanceTypeFilter,
  GlobalFilterCriteria,
  PeriodPreset,
  ProviderFilter,
} from '../models/dashboard.models';

function pad2(n: number): string {
  return String(n).padStart(2, '0');
}

export function formatLocalDateTimeInput(d: Date): string {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}T${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
}

export function localInputToUtcIso(localValue: string, endOfMinute = false): string | null {
  if (!localValue || !localValue.trim()) {
    return null;
  }
  const d = new Date(localValue);
  if (Number.isNaN(d.getTime())) {
    return null;
  }
  if (endOfMinute) {
    d.setSeconds(59, 999);
  }
  return d.toISOString();
}

export function computePresetRange(
  preset: PeriodPreset,
  now: Date = new Date(),
): { fromLocal: string; toLocal: string } {
  const endOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 23, 59, 59);

  if (preset === 'all') {
    return { fromLocal: '', toLocal: '' };
  }
  if (preset === 'today') {
    const start = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 0, 0, 0);
    return { fromLocal: formatLocalDateTimeInput(start), toLocal: formatLocalDateTimeInput(endOfToday) };
  }
  if (preset === 'yesterday') {
    const yStart = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1, 0, 0, 0);
    const yEnd = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1, 23, 59, 59);
    return { fromLocal: formatLocalDateTimeInput(yStart), toLocal: formatLocalDateTimeInput(yEnd) };
  }
  if (preset === '7d') {
    const start = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 6, 0, 0, 0);
    return { fromLocal: formatLocalDateTimeInput(start), toLocal: formatLocalDateTimeInput(endOfToday) };
  }
  if (preset === 'this_month') {
    const start = new Date(now.getFullYear(), now.getMonth(), 1, 0, 0, 0);
    const end = new Date(now.getFullYear(), now.getMonth() + 1, 0, 23, 59, 59);
    return { fromLocal: formatLocalDateTimeInput(start), toLocal: formatLocalDateTimeInput(end) };
  }
  if (preset === 'last_month') {
    const start = new Date(now.getFullYear(), now.getMonth() - 1, 1, 0, 0, 0);
    const end = new Date(now.getFullYear(), now.getMonth(), 0, 23, 59, 59);
    return { fromLocal: formatLocalDateTimeInput(start), toLocal: formatLocalDateTimeInput(end) };
  }
  // 30d default
  const start = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 29, 0, 0, 0);
  return { fromLocal: formatLocalDateTimeInput(start), toLocal: formatLocalDateTimeInput(endOfToday) };
}

export const DEFAULT_PERIOD_PRESET: PeriodPreset = 'this_month';

function createInitialCriteria(): GlobalFilterCriteria {
  const range = computePresetRange(DEFAULT_PERIOD_PRESET);
  return {
    preset: DEFAULT_PERIOD_PRESET,
    fromLocal: range.fromLocal,
    toLocal: range.toLocal,
    loginsOrGroups: [],
    firstName: '',
    balanceType: '',
    provider: '',
  };
}

@Injectable({ providedIn: 'root' })
export class FilterStateService {
  private readonly _criteria = signal<GlobalFilterCriteria>(createInitialCriteria());
  private readonly _sheetOpen = signal(false);

  readonly criteria = this._criteria.asReadonly();
  readonly sheetOpen = this._sheetOpen.asReadonly();

  readonly fromUtc = computed(() => localInputToUtcIso(this._criteria().fromLocal, false));
  readonly toUtc = computed(() => localInputToUtcIso(this._criteria().toLocal, true));

  readonly activeFilterCount = computed(() => {
    const c = this._criteria();
    let count = 0;
    if (c.preset !== DEFAULT_PERIOD_PRESET) count++;
    count += c.loginsOrGroups.length;
    if (c.firstName.trim()) count++;
    if (c.balanceType) count++;
    if (c.provider) count++;
    return count;
  });

  readonly periodLabel = computed(() => {
    const c = this._criteria();
    switch (c.preset) {
      case 'today':
        return 'Сегодня';
      case 'yesterday':
        return 'Вчера';
      case '7d':
        return '7д';
      case '30d':
        return '30д';
      case 'this_month':
        return 'Этот месяц';
      case 'last_month':
        return 'Прошлый месяц';
      case 'all':
        return 'Весь период';
      case 'custom': {
        const f = c.fromLocal ? c.fromLocal.slice(5, 10).split('-').reverse().join('.') : '...';
        const t = c.toLocal ? c.toLocal.slice(5, 10).split('-').reverse().join('.') : '...';
        return `${f}–${t}`;
      }
    }
  });

  readonly summaryPillLabel = computed(() => {
    const c = this._criteria();
    const parts: string[] = [`За период: ${this.periodLabel()}`];

    if (c.loginsOrGroups.length === 1) {
      parts.push(c.loginsOrGroups[0]);
    } else if (c.loginsOrGroups.length > 1) {
      parts.push(`${c.loginsOrGroups.length} юзера`);
    } else if (c.firstName.trim()) {
      parts.push(c.firstName.trim());
    } else {
      parts.push('Все юзеры');
    }

    if (c.provider) parts.push(c.provider);
    if (c.balanceType === 'GROUP') parts.push('Групповой');
    if (c.balanceType === 'INDIVIDUAL') parts.push('Личный');

    return parts.join(' • ');
  });

  openSheet(): void {
    this._sheetOpen.set(true);
  }

  closeSheet(): void {
    this._sheetOpen.set(false);
  }

  apply(next: GlobalFilterCriteria): void {
    this._criteria.set({
      ...next,
      loginsOrGroups: [...next.loginsOrGroups],
    });
    this._sheetOpen.set(false);
  }

  reset(): void {
    this._criteria.set(createInitialCriteria());
  }

  setProvider(provider: ProviderFilter): void {
    this._criteria.update((curr) => ({ ...curr, provider }));
  }

  setBalanceType(balanceType: BalanceTypeFilter): void {
    this._criteria.update((curr) => ({ ...curr, balanceType }));
  }

  filterByUser(loginOrGroup: string): void {
    this._criteria.update((curr) => ({
      ...curr,
      preset: 'all',
      fromLocal: '',
      toLocal: '',
      loginsOrGroups: loginOrGroup ? [loginOrGroup] : [],
      firstName: '',
    }));
  }
}
