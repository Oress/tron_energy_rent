import { Injectable, InjectionToken, inject } from '@angular/core';

function resolveLocalStorage(): Storage | null {
  try {
    if (typeof globalThis === 'undefined' || !('localStorage' in globalThis)) {
      return null;
    }
    return globalThis.localStorage;
  } catch {
    return null;
  }
}

export const BROWSER_STORAGE = new InjectionToken<Storage | null>('BROWSER_STORAGE', {
  providedIn: 'root',
  factory: resolveLocalStorage,
});

@Injectable({ providedIn: 'root' })
export class BrowserStorageService {
  private readonly storage = inject(BROWSER_STORAGE);

  getJson<T>(key: string): T | null {
    if (!this.storage) {
      return null;
    }
    try {
      const raw = this.storage.getItem(key);
      if (raw === null) {
        return null;
      }
      return JSON.parse(raw) as T;
    } catch {
      return null;
    }
  }

  setJson(key: string, value: unknown): boolean {
    if (!this.storage) {
      return false;
    }
    try {
      this.storage.setItem(key, JSON.stringify(value));
      return true;
    } catch {
      return false;
    }
  }

  remove(key: string): void {
    if (!this.storage) {
      return;
    }
    try {
      this.storage.removeItem(key);
    } catch {
      // Ignore storage access errors (e.g. restricted private browsing).
    }
  }
}
