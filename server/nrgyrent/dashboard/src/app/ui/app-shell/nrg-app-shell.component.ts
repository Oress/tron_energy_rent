import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { FilterStateService } from '../../core/services/filter-state.service';
import { NrgFilterSheetComponent } from '../filter-sheet/nrg-filter-sheet.component';

interface NavTab {
  path: string;
  label: string;
  icon: string;
}

@Component({
  selector: 'nrg-app-shell',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, NrgFilterSheetComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="nrg-shell">
      <header class="nrg-topbar">
        <div class="nrg-topbar__inner">
          <a class="nrg-brand" routerLink="/overview">
            <span class="nrg-brand__icon">
              <span class="material-symbols-outlined filled">electric_bolt</span>
              <span class="nrg-live-dot">
                <span class="nrg-live-dot__ping"></span>
                <span class="nrg-live-dot__core"></span>
              </span>
            </span>
            <span class="nrg-title-md nrg-brand__name">NRGYRent • Live</span>
          </a>

          <nav class="nrg-desktop-nav" aria-label="Основная навигация">
            @for (tab of tabs; track tab.path) {
              <a
                class="nrg-desktop-nav__link nrg-label-md"
                [routerLink]="tab.path"
                routerLinkActive="nrg-desktop-nav__link--active"
              >
                {{ tab.label }}
              </a>
            }
          </nav>

          <div class="nrg-topbar__actions">
            <button
              type="button"
              class="nrg-filter-pill nrg-label-sm nrg-filter-pill--desktop"
              (click)="filterState.openSheet()"
            >
              <span class="nrg-filter-pill__dot"></span>
              <span class="nrg-truncate">{{ filterState.summaryPillLabel() }}</span>
            </button>

            <button
              type="button"
              class="nrg-icon-btn"
              title="Инспектор заказа (itrx.io / tx hash)"
              aria-label="Инспектор заказа"
              (click)="openInspector()"
            >
              <span class="material-symbols-outlined">search</span>
            </button>

            <button
              type="button"
              class="nrg-icon-btn"
              [title]="'Выйти (' + adminDisplay() + ')'"
              aria-label="Выйти"
              (click)="auth.logout()"
            >
              <span class="material-symbols-outlined">logout</span>
            </button>
          </div>
        </div>

        <div class="nrg-mobile-strip">
          <button
            type="button"
            class="nrg-filter-pill nrg-label-sm"
            (click)="filterState.openSheet()"
          >
            <span class="nrg-filter-pill__dot"></span>
            <span class="nrg-truncate">{{ filterState.summaryPillLabel() }}</span>
          </button>
          <span class="nrg-mono-sm nrg-text-muted nrg-strip-net">TRON Mainnet</span>
        </div>
      </header>

      <main class="nrg-main">
        <router-outlet />
      </main>

      <nav class="nrg-bottom-nav" aria-label="Мобильная навигация">
        @for (tab of tabs; track tab.path) {
          <a
            class="nrg-bottom-nav__item"
            [routerLink]="tab.path"
            routerLinkActive="nrg-bottom-nav__item--active"
          >
            <span class="material-symbols-outlined nrg-bottom-nav__icon">{{ tab.icon }}</span>
            <span class="nrg-label-sm">{{ tab.label }}</span>
          </a>
        }
      </nav>

      <nrg-filter-sheet />
    </div>
  `,
  styles: `
    .nrg-shell {
      min-height: 100dvh;
      display: flex;
      flex-direction: column;
      padding-bottom: calc(var(--nrg-bottom-nav-height) + 18px);
    }

    @media (min-width: 768px) {
      .nrg-shell {
        padding-bottom: 32px;
      }
    }

    .nrg-topbar {
      position: sticky;
      top: 0;
      z-index: var(--nrg-z-header);
      background: rgba(15, 19, 28, 0.94);
      backdrop-filter: blur(12px);
      border-bottom: 1px solid var(--nrg-border-subtle);
    }

    .nrg-topbar__inner {
      max-width: var(--nrg-max-width);
      margin: 0 auto;
      padding: 10px 16px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
    }

    .nrg-brand {
      display: flex;
      align-items: center;
      gap: 10px;
      min-width: 0;
    }

    .nrg-brand__icon {
      position: relative;
      width: 32px;
      height: 32px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-border);
      color: var(--nrg-primary);
      display: inline-flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }

    .nrg-live-dot {
      position: absolute;
      top: -3px;
      right: -3px;
      width: 10px;
      height: 10px;
      display: flex;
    }

    .nrg-live-dot__ping {
      position: absolute;
      inset: 0;
      border-radius: 9999px;
      background: var(--nrg-tertiary);
      opacity: 0.75;
      animation: nrg-ping 1.8s cubic-bezier(0, 0, 0.2, 1) infinite;
    }

    .nrg-live-dot__core {
      position: relative;
      width: 10px;
      height: 10px;
      border-radius: 9999px;
      background: var(--nrg-tertiary);
    }

    .nrg-brand__name {
      font-weight: 700;
      letter-spacing: -0.01em;
      white-space: nowrap;
    }

    .nrg-desktop-nav {
      display: none;
      align-items: center;
      gap: 4px;
    }

    @media (min-width: 768px) {
      .nrg-desktop-nav {
        display: flex;
      }
    }

    .nrg-desktop-nav__link {
      padding: 6px 12px;
      border-radius: var(--nrg-radius-md);
      color: var(--nrg-on-surface-variant);
      transition: background-color var(--nrg-motion-fast), color var(--nrg-motion-fast);
    }

    .nrg-desktop-nav__link:hover {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
    }

    .nrg-desktop-nav__link--active {
      background: var(--nrg-surface-container);
      color: var(--nrg-primary);
      font-weight: 600;
    }

    .nrg-topbar__actions {
      display: flex;
      align-items: center;
      gap: 8px;
      min-width: 0;
    }

    .nrg-filter-pill {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      max-width: 240px;
      padding: 5px 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-border);
      color: var(--nrg-on-surface-variant);
      transition: all var(--nrg-motion-fast);
    }

    .nrg-filter-pill:hover {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
      border-color: var(--nrg-primary-border);
    }

    .nrg-filter-pill--desktop {
      display: none;
    }

    @media (min-width: 640px) {
      .nrg-filter-pill--desktop {
        display: inline-flex;
      }
    }

    .nrg-filter-pill__dot {
      width: 6px;
      height: 6px;
      border-radius: 9999px;
      background: var(--nrg-primary-container);
      flex-shrink: 0;
    }

    .nrg-icon-btn {
      width: 34px;
      height: 34px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-border);
      color: var(--nrg-on-surface-variant);
      display: inline-flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
      transition: all var(--nrg-motion-fast);
    }

    .nrg-icon-btn:hover {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
      border-color: var(--nrg-primary-border);
    }

    .nrg-icon-btn .material-symbols-outlined {
      font-size: 18px;
    }

    .nrg-mobile-strip {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      padding: 0 16px 10px;
    }

    @media (min-width: 640px) {
      .nrg-mobile-strip {
        display: none;
      }
    }

    .nrg-strip-net {
      white-space: nowrap;
      flex-shrink: 0;
    }

    .nrg-main {
      flex: 1;
      width: 100%;
      max-width: var(--nrg-max-width);
      margin: 0 auto;
      padding: 12px 16px 0;
    }

    .nrg-bottom-nav {
      position: fixed;
      bottom: 0;
      left: 0;
      right: 0;
      z-index: var(--nrg-z-nav);
      display: grid;
      grid-template-columns: repeat(5, minmax(0, 1fr));
      gap: 4px;
      padding: 6px 8px calc(6px + env(safe-area-inset-bottom, 0px));
      background: rgba(28, 32, 40, 0.96);
      backdrop-filter: blur(12px);
      border-top: 1px solid var(--nrg-border);
      box-shadow: var(--nrg-shadow-md);
    }

    @media (min-width: 768px) {
      .nrg-bottom-nav {
        display: none;
      }
    }

    .nrg-bottom-nav__item {
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 2px;
      padding: 6px 4px;
      border-radius: var(--nrg-radius-md);
      color: var(--nrg-on-surface-variant);
      transition: all var(--nrg-motion-fast);
    }

    .nrg-bottom-nav__item--active {
      background: var(--nrg-primary-container);
      color: var(--nrg-on-primary-fixed);
      font-weight: 600;
    }

    .nrg-bottom-nav__item--active .nrg-bottom-nav__icon {
      font-variation-settings: 'FILL' 1, 'wght' 400, 'GRAD' 0, 'opsz' 24;
    }

    .nrg-bottom-nav__icon {
      font-size: 20px;
    }
  `,
})
export class NrgAppShellComponent {
  readonly auth = inject(AuthService);
  readonly filterState = inject(FilterStateService);
  private readonly router = inject(Router);

  readonly tabs: NavTab[] = [
    { path: '/overview', label: 'Обзор', icon: 'dashboard' },
    { path: '/orders', label: 'Заказы', icon: 'receipt_long' },
    { path: '/cashflow', label: 'Касса', icon: 'account_balance_wallet' },
    { path: '/users', label: 'Юзеры', icon: 'group' },
    { path: '/aml', label: 'AML', icon: 'verified_user' },
  ];

  adminDisplay(): string {
    const u = this.auth.user();
    if (!u) return '';
    return u.username ? `@${u.username}` : `ID ${u.telegramId}`;
  }

  openInspector(): void {
    void this.router.navigate(['/orders/inspect']);
  }
}
