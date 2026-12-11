import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { catchError, firstValueFrom, of, tap } from 'rxjs';
import { AdminProfile } from '../models/dashboard.models';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private readonly _user = signal<AdminProfile | null>(null);
  private readonly _initialized = signal(false);
  private initPromise: Promise<boolean> | null = null;

  readonly user = this._user.asReadonly();
  readonly initialized = this._initialized.asReadonly();
  readonly isAuthenticated = computed(() => this._user() !== null);

  ensureSessionLoaded(): Promise<boolean> {
    if (this._initialized()) {
      return Promise.resolve(this.isAuthenticated());
    }
    if (!this.initPromise) {
      this.initPromise = firstValueFrom(
        this.http.get<AdminProfile>('/api/dashboard/auth/me', { withCredentials: true }).pipe(
          tap((profile) => {
            this._user.set(profile);
            this._initialized.set(true);
          }),
          catchError(() => {
            this._user.set(null);
            this._initialized.set(true);
            return of(null);
          }),
        ),
      ).then((profile) => profile !== null);
    }
    return this.initPromise;
  }

  login(identifier: string, password: string) {
    return this.http
      .post<AdminProfile>(
        '/api/dashboard/auth/login',
        { identifier, password },
        { withCredentials: true },
      )
      .pipe(
        tap((profile) => {
          this._user.set(profile);
          this._initialized.set(true);
          this.initPromise = Promise.resolve(true);
        }),
      );
  }

  async logout(): Promise<void> {
    try {
      await firstValueFrom(
        this.http.post('/api/dashboard/auth/logout', {}, { withCredentials: true }),
      );
    } catch {
      // ignore network error during logout
    } finally {
      this.clearSession();
      await this.router.navigate(['/login']);
    }
  }

  clearSession(): void {
    this._user.set(null);
    this._initialized.set(true);
    this.initPromise = Promise.resolve(false);
  }
}
