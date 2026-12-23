import { Injectable, computed, inject, signal } from '@angular/core';
import {
  BalanceTypeFilter,
  GlobalFilterCriteria,
  PeriodPreset,
  ProviderFilter,
} from '../models/dashboard.models';
import { BrowserStorageService } from './browser-storage.service';

export const GLOBAL_FILTER_STORAGE_KEY = 'nrg_dashboard:global_filter:v1';

interface StoredGlobalFilterEnvelope {
  version: 1;
  preset: PeriodPreset;
  fromLocal?: string;
  toLocal?: string;
  loginsOrGroups: string[];
  firstName: string;
  balanceType: BalanceTypeFilter;
  provider: ProviderFilter;
}

const VALID_PERIOD_PRESETS: ReadonlySet<string> = new Set<PeriodPreset>([
  'today',
  'yesterday',
  '7d',
  '30d',
  'this_month',
  'last_month',
  'all',
  'custom',
]);

const VALID_BALANCE_TYPES: ReadonlySet<string> = new Set<BalanceTypeFilter>([
  '',
  'INDIVIDUAL',
  'GROUP',
]);

const VALID_PROVIDERS: ReadonlySet<string> = new Set<ProviderFilter>([
  '',
  'NETTS',
  'ITRX',
  'TRXX',
  'CATFEE',
]);

const LOCAL_DATETIME_RE = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2})?$/;
const MAX_STORED_LOGINS = 200;

function isPlainRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function sanitizeLocalDateTime(value: unknown): { value: string; invalid: boolean } {
  if (value === undefined || value === null || value === '') {
    return { value: '', invalid: false };
  }
  if (typeof value !== 'string') {
    return { value: '', invalid: true };
  }
  const trimmed = value.trim();
  if (!trimmed) {
    return { value: '', invalid: false };
  }
  if (!LOCAL_DATETIME_RE.test(trimmed) || localInputToUtcIso(trimmed) === null) {
    return { value: '', invalid: true };
  }
  return { value: trimmed, invalid: false };
}

function isDefaultCriteria(c: GlobalFilterCriteria): boolean {
  return (
    c.preset === DEFAULT_PERIOD_PRESET &&
    c.loginsOrGroups.length === 0 &&
    c.firstName.trim() === '' &&
    c.balanceType === '' &&
    c.provider === ''
  );
}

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

function createInitialCriteria(now: Date = new Date()): GlobalFilterCriteria {
  const range = computePresetRange(DEFAULT_PERIOD_PRESET, now);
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

export function parseStoredGlobalFilter(
  raw: unknown,
  now: Date = new Date(),
): GlobalFilterCriteria {
  if (!isPlainRecord(raw) || raw['version'] !== 1) {
    return createInitialCriteria(now);
  }

  let preset: PeriodPreset =
    typeof raw['preset'] === 'string' && VALID_PERIOD_PRESETS.has(raw['preset'])
      ? (raw['preset'] as PeriodPreset)
      : DEFAULT_PERIOD_PRESET;

  let fromLocal: string;
  let toLocal: string;
  if (preset === 'custom') {
    const fromCheck = sanitizeLocalDateTime(raw['fromLocal']);
    const toCheck = sanitizeLocalDateTime(raw['toLocal']);
    if ((fromCheck.invalid || toCheck.invalid) && !fromCheck.value && !toCheck.value) {
      preset = DEFAULT_PERIOD_PRESET;
      const range = computePresetRange(preset, now);
      fromLocal = range.fromLocal;
      toLocal = range.toLocal;
    } else {
      fromLocal = fromCheck.value;
      toLocal = toCheck.value;
    }
  } else {
    const range = computePresetRange(preset, now);
    fromLocal = range.fromLocal;
    toLocal = range.toLocal;
  }

  const rawLogins = Array.isArray(raw['loginsOrGroups']) ? raw['loginsOrGroups'] : [];
  const loginsOrGroups = Array.from(
    new Set(
      rawLogins.filter(
        (item): item is string => typeof item === 'string' && item.trim().length > 0,
      ),
    ),
  ).slice(0, MAX_STORED_LOGINS);

  const firstName = typeof raw['firstName'] === 'string' ? raw['firstName'] : '';
  const balanceType: BalanceTypeFilter =
    typeof raw['balanceType'] === 'string' && VALID_BALANCE_TYPES.has(raw['balanceType'])
      ? (raw['balanceType'] as BalanceTypeFilter)
      : '';
  const provider: ProviderFilter =
    typeof raw['provider'] === 'string' && VALID_PROVIDERS.has(raw['provider'])
      ? (raw['provider'] as ProviderFilter)
      : '';

  return {
    preset,
    fromLocal,
    toLocal,
    loginsOrGroups,
    firstName,
    balanceType,
    provider,
  };
}

@Injectable({ providedIn: 'root' })
export class FilterStateService {
  private readonly storage = inject(BrowserStorageService);
  private readonly _criteria = signal<GlobalFilterCriteria>(this.loadInitialCriteria());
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
    const normalized: GlobalFilterCriteria = {
      ...next,
      loginsOrGroups: Array.from(
        new Set(next.loginsOrGroups.filter((v) => v.trim().length > 0)),
      ).slice(0, MAX_STORED_LOGINS),
    };
    this.updateAndPersist(normalized);
    this._sheetOpen.set(false);
  }

  reset(): void {
    this._criteria.set(createInitialCriteria());
    this.storage.remove(GLOBAL_FILTER_STORAGE_KEY);
  }

  setProvider(provider: ProviderFilter): void {
    this.updateAndPersist({ ...this._criteria(), provider });
  }

  setBalanceType(balanceType: BalanceTypeFilter): void {
    this.updateAndPersist({ ...this._criteria(), balanceType });
  }

  filterByUser(loginOrGroup: string): void {
    this.updateAndPersist({
      ...this._criteria(),
      preset: 'all',
      fromLocal: '',
      toLocal: '',
      loginsOrGroups: loginOrGroup ? [loginOrGroup] : [],
      firstName: '',
    });
  }

  private loadInitialCriteria(): GlobalFilterCriteria {
    return parseStoredGlobalFilter(this.storage.getJson<unknown>(GLOBAL_FILTER_STORAGE_KEY));
  }

  private updateAndPersist(next: GlobalFilterCriteria): void {
    this._criteria.set(next);
    if (isDefaultCriteria(next)) {
      this.storage.remove(GLOBAL_FILTER_STORAGE_KEY);
      return;
    }

    const payload: StoredGlobalFilterEnvelope = {
      version: 1,
      preset: next.preset,
      ...(next.preset === 'custom'
        ? { fromLocal: next.fromLocal, toLocal: next.toLocal }
        : {}),
      loginsOrGroups: [...next.loginsOrGroups],
      firstName: next.firstName,
      balanceType: next.balanceType,
      provider: next.provider,
    };
    this.storage.setJson(GLOBAL_FILTER_STORAGE_KEY, payload);
  }
}
