import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { NrgButtonComponent, NrgCardComponent } from '../../ui';

@Component({
  selector: 'nrg-login-page',
  standalone: true,
  imports: [FormsModule, NrgCardComponent, NrgButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="login-page">
      <div class="login-box">
        <div class="login-brand">
          <span class="login-brand__icon">
            <span class="material-symbols-outlined filled">electric_bolt</span>
          </span>
          <div>
            <h1 class="nrg-headline-sm login-brand__title">NRGYRent Ops</h1>
            <p class="nrg-label-md nrg-text-muted login-brand__sub">
              Панель администратора • TRON Mainnet
            </p>
          </div>
        </div>

        <nrg-card surface="low" padding="lg">
          <form class="login-form" (ngSubmit)="submit()">
            <div class="login-field">
              <label class="nrg-label-md nrg-text-secondary" for="login-id">
                Telegram логин или ID
              </label>
              <input
                id="login-id"
                name="identifier"
                type="text"
                autocomplete="username"
                class="nrg-input nrg-input-mono"
                placeholder="@username или 123456789"
                [ngModel]="identifier()"
                (ngModelChange)="identifier.set($event)"
                required
              />
            </div>

            <div class="login-field">
              <label class="nrg-label-md nrg-text-secondary" for="login-password">Пароль</label>
              <div class="login-pass-wrap">
                <input
                  id="login-password"
                  name="password"
                  [type]="showPassword() ? 'text' : 'password'"
                  autocomplete="current-password"
                  class="nrg-input nrg-input-mono login-pass-input"
                  placeholder="Одноразовый пароль из бота"
                  [ngModel]="password()"
                  (ngModelChange)="password.set($event)"
                  required
                />
                <button
                  type="button"
                  class="login-eye-btn"
                  [attr.aria-label]="showPassword() ? 'Скрыть пароль' : 'Показать пароль'"
                  (click)="showPassword.set(!showPassword())"
                >
                  <span class="material-symbols-outlined">
                    {{ showPassword() ? 'visibility_off' : 'visibility' }}
                  </span>
                </button>
              </div>
            </div>

            @if (errorMessage()) {
              <div class="login-error nrg-body-sm" role="alert">
                <span class="material-symbols-outlined">error</span>
                <span>{{ errorMessage() }}</span>
              </div>
            }

            <nrg-button
              type="submit"
              variant="primary"
              size="lg"
              [block]="true"
              [loading]="submitting()"
              [disabled]="!identifier().trim() || !password()"
            >
              Войти в дашборд
            </nrg-button>
          </form>
        </nrg-card>

        <div class="login-hint nrg-label-sm">
          <span class="material-symbols-outlined">vpn_key</span>
          <span>
            Доступ только для администраторов. Создать или сбросить пароль можно в Telegram-боте:
            <strong>Админка → 📊 Веб-дашборд</strong>.
          </span>
        </div>
      </div>
    </div>
  `,
  styles: `
    .login-page {
      min-height: 100dvh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 20px 16px;
      background:
        radial-gradient(circle at 50% 0%, rgba(59, 130, 246, 0.14), transparent 55%),
        var(--nrg-surface);
    }

    .login-box {
      width: 100%;
      max-width: 400px;
      display: flex;
      flex-direction: column;
      gap: 16px;
    }

    .login-brand {
      display: flex;
      align-items: center;
      gap: 12px;
      padding: 0 4px;
    }

    .login-brand__icon {
      width: 44px;
      height: 44px;
      border-radius: var(--nrg-radius-lg);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-primary-border);
      color: var(--nrg-primary);
      display: inline-flex;
      align-items: center;
      justify-content: center;
    }

    .login-brand__icon .material-symbols-outlined {
      font-size: 24px;
    }

    .login-brand__title {
      margin: 0;
    }

    .login-brand__sub {
      margin: 2px 0 0;
    }

    .login-form {
      display: flex;
      flex-direction: column;
      gap: 14px;
    }

    .login-field {
      display: flex;
      flex-direction: column;
      gap: 6px;
    }

    .login-pass-wrap {
      position: relative;
    }

    .login-pass-input {
      padding-right: 40px;
    }

    .login-eye-btn {
      position: absolute;
      right: 6px;
      top: 50%;
      transform: translateY(-50%);
      width: 28px;
      height: 28px;
      border: none;
      border-radius: var(--nrg-radius-sm);
      background: transparent;
      color: var(--nrg-on-surface-variant);
      display: inline-flex;
      align-items: center;
      justify-content: center;
    }

    .login-eye-btn:hover {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
    }

    .login-error {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 10px 12px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-secondary-soft);
      border: 1px solid var(--nrg-secondary-border);
      color: var(--nrg-secondary);
    }

    .login-error .material-symbols-outlined {
      font-size: 18px;
      flex-shrink: 0;
    }

    .login-hint {
      display: flex;
      align-items: flex-start;
      gap: 8px;
      padding: 12px;
      border-radius: var(--nrg-radius-lg);
      background: var(--nrg-surface-low);
      border: 1px solid var(--nrg-border-subtle);
      color: var(--nrg-on-surface-variant);
    }

    .login-hint .material-symbols-outlined {
      font-size: 16px;
      color: var(--nrg-primary);
      margin-top: 1px;
      flex-shrink: 0;
    }
  `,
})
export class LoginPageComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  readonly identifier = signal('');
  readonly password = signal('');
  readonly showPassword = signal(false);
  readonly submitting = signal(false);
  readonly errorMessage = signal<string | null>(null);

  submit(): void {
    if (!this.identifier().trim() || !this.password() || this.submitting()) {
      return;
    }
    this.submitting.set(true);
    this.errorMessage.set(null);

    this.auth.login(this.identifier().trim(), this.password()).subscribe({
      next: () => {
        this.submitting.set(false);
        void this.router.navigate(['/overview']);
      },
      error: (err: unknown) => {
        this.submitting.set(false);
        if (err instanceof HttpErrorResponse && err.status === 429) {
          this.errorMessage.set('Слишком много попыток входа. Повторите через несколько минут.');
        } else if (err instanceof HttpErrorResponse && err.status === 401) {
          this.errorMessage.set('Неверный логин или пароль администратора.');
        } else {
          this.errorMessage.set('Ошибка соединения с сервером. Попробуйте ещё раз.');
        }
      },
    });
  }
}
