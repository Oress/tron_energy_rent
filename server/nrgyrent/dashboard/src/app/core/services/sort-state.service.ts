import { Injectable, Signal, computed, inject, signal } from '@angular/core';
import { SortDirection } from '../models/dashboard.models';
import { BrowserStorageService } from './browser-storage.service';

export const SORTINGS_STORAGE_KEY = 'nrg_dashboard:sortings:v1';

export interface SortPreference<TField extends string = string> {
  sortBy: TField;
  sortDir: SortDirection;
}

export interface SortStateConfig<TField extends string> {
  key: string;
  defaultSortBy: TField;
  defaultSortDir: SortDirection;
  allowedFields: readonly TField[];
}

interface StoredSortingsEnvelope {
  version: 1;
  entries: Record<string, SortPreference>;
}

const VALID_SORT_DIRECTIONS: ReadonlySet<string> = new Set<SortDirection>(['asc', 'desc']);

function isPlainRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function parseStoredSortings(raw: unknown): Record<string, SortPreference> {
  if (!isPlainRecord(raw) || raw['version'] !== 1 || !isPlainRecord(raw['entries'])) {
    return {};
  }

  const parsed: Record<string, SortPreference> = {};
  for (const [key, entry] of Object.entries(raw['entries'])) {
    if (!key.trim() || !isPlainRecord(entry)) {
      continue;
    }
    const sortBy = entry['sortBy'];
    const sortDir = entry['sortDir'];
    if (
      typeof sortBy === 'string' &&
      sortBy.trim().length > 0 &&
      typeof sortDir === 'string' &&
      VALID_SORT_DIRECTIONS.has(sortDir)
    ) {
      parsed[key] = { sortBy: sortBy.trim(), sortDir: sortDir as SortDirection };
    }
  }
  return parsed;
}

@Injectable({ providedIn: 'root' })
export class SortStateService {
  private readonly storage = inject(BrowserStorageService);
  private readonly _entries = signal<Record<string, SortPreference>>(this.readFromStorage());

  readonly entries = this._entries.asReadonly();

  select<TField extends string>(config: SortStateConfig<TField>): Signal<SortPreference<TField>> {
    const allowed = new Set<string>(config.allowedFields);
    return computed(() => this.resolveEntry(this._entries(), config, allowed));
  }

  get<TField extends string>(config: SortStateConfig<TField>): SortPreference<TField> {
    const allowed = new Set<string>(config.allowedFields);
    return this.resolveEntry(this._entries(), config, allowed);
  }

  set<TField extends string>(key: string, sortBy: TField, sortDir: SortDirection): void {
    const safeDir: SortDirection = VALID_SORT_DIRECTIONS.has(sortDir) ? sortDir : 'desc';
    const nextPref: SortPreference = { sortBy, sortDir: safeDir };
    this._entries.update((curr) => ({ ...curr, [key]: nextPref }));

    const mergedForStorage: Record<string, SortPreference> = {
      ...this.readFromStorage(),
      [key]: nextPref,
    };
    this.writeToStorage(mergedForStorage);
  }

  reset(key: string): void {
    this._entries.update((curr) => {
      if (!Object.hasOwn(curr, key)) {
        return curr;
      }
      const next = { ...curr };
      delete next[key];
      return next;
    });

    const latest = this.readFromStorage();
    if (Object.hasOwn(latest, key)) {
      delete latest[key];
      this.writeToStorage(latest);
    }
  }

  resetAll(): void {
    this._entries.set({});
    this.storage.remove(SORTINGS_STORAGE_KEY);
  }

  private resolveEntry<TField extends string>(
    entries: Record<string, SortPreference>,
    config: SortStateConfig<TField>,
    allowed: ReadonlySet<string>,
  ): SortPreference<TField> {
    if (Object.hasOwn(entries, config.key)) {
      const saved = entries[config.key];
      if (allowed.has(saved.sortBy) && VALID_SORT_DIRECTIONS.has(saved.sortDir)) {
        return {
          sortBy: saved.sortBy as TField,
          sortDir: saved.sortDir,
        };
      }
    }
    return {
      sortBy: config.defaultSortBy,
      sortDir: config.defaultSortDir,
    };
  }

  private readFromStorage(): Record<string, SortPreference> {
    return parseStoredSortings(this.storage.getJson<unknown>(SORTINGS_STORAGE_KEY));
  }

  private writeToStorage(entries: Record<string, SortPreference>): void {
    if (Object.keys(entries).length === 0) {
      this.storage.remove(SORTINGS_STORAGE_KEY);
      return;
    }
    const envelope: StoredSortingsEnvelope = {
      version: 1,
      entries,
    };
    this.storage.setJson(SORTINGS_STORAGE_KEY, envelope);
  }
}
