import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  PageResponse,
  ReferralPayoutItem,
  ReferralTreeNode,
  UserProfitItem,
  UsersCounts,
  UserWithoutReferral,
} from '../../core/models/dashboard.models';
import { LocalDatePipe } from '../../core/pipes/local-date.pipe';
import { TrxPipe } from '../../core/pipes/trx.pipe';
import { DashboardApiService } from '../../core/services/dashboard-api.service';
import { FilterStateService } from '../../core/services/filter-state.service';
import {
  NrgBadgeComponent,
  NrgCardComponent,
  NrgCopyChipComponent,
  NrgDataTableComponent,
  NrgEmptyStateComponent,
  NrgPaginationComponent,
  NrgSegmentedTabsComponent,
  NrgSkeletonComponent,
  NrgTabItem,
} from '../../ui';

type UsersTab = 'profit' | 'tree' | 'payouts' | 'unassigned';

@Component({
  selector: 'nrg-users-page',
  standalone: true,
  imports: [
    FormsModule,
    TrxPipe,
    LocalDatePipe,
    NrgCardComponent,
    NrgBadgeComponent,
    NrgCopyChipComponent,
    NrgSegmentedTabsComponent,
    NrgDataTableComponent,
    NrgPaginationComponent,
    NrgEmptyStateComponent,
    NrgSkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="usr-page">
      <nrg-segmented-tabs
        [tabs]="tabs()"
        [activeId]="activeTab()"
        [stretch]="false"
        (activeChange)="onTabChange($event)"
      />

      <!-- Unassigned Referral Alert Banner (visible on Profit tab if > 0) -->
      @if (activeTab() === 'profit' && withoutRef().length > 0) {
        <nrg-card surface="low" tone="alert" padding="md">
          <div class="usr-alert">
            <div class="usr-alert__left">
              <span class="material-symbols-outlined usr-alert__icon">person_alert</span>
              <div class="usr-alert__text">
                <p class="nrg-label-md usr-alert__title">
                  {{ withoutRef().length }} без реф. программы:
                  <span class="nrg-text-loss">
                    {{
                      withoutRef()[0].username
                        ? '@' + withoutRef()[0].username
                        : withoutRef()[0].firstName || ('ID ' + withoutRef()[0].telegramId)
                    }}
                  </span>
                </p>
                <p class="nrg-mono-sm nrg-text-secondary usr-alert__meta">
                  TG: {{ withoutRef()[0].telegramId }} • bal: {{ withoutRef()[0].balanceId ?? '—' }}
                  @if (withoutRef()[0].groupBalanceId) {
                    / grp: {{ withoutRef()[0].groupBalanceId }}
                  }
                </p>
              </div>
            </div>
            <button
              type="button"
              class="usr-alert__btn nrg-label-sm"
              (click)="onTabChange('unassigned')"
            >
              Показать всех →
            </button>
          </div>
        </nrg-card>
      }

      @if (activeTab() !== 'unassigned') {
        <div class="usr-search-wrap">
          <span class="material-symbols-outlined usr-search-icon">search</span>
          <input
            type="text"
            class="nrg-input usr-search-input"
            placeholder="Поиск по @логину, имени, группе или рефереру..."
            [ngModel]="searchInput()"
            (ngModelChange)="onSearchChange($event)"
          />
        </div>
      }

      <!-- TAB 1: PROFITABILITY -->
      @if (activeTab() === 'profit') {
        @if (loading() && !profitPage()) {
          <nrg-skeleton [count]="4" [height]="136" />
        } @else if (profitPage(); as pp) {
          @if (pp.items.length === 0) {
            <nrg-empty-state icon="group" title="Пользователи не найдены" />
          } @else {
            <!-- Mobile Cards -->
            <div class="nrg-mobile-only usr-cards">
              @for (u of pp.items; track u.balanceId) {
                <nrg-card surface="low" padding="md">
                  <div class="usr-card">
                    <div class="usr-card__head">
                      <div class="usr-card__tags">
                        <span class="nrg-title-md nrg-truncate">{{ formatProfitName(u) }}</span>
                        <nrg-badge [tone]="u.balanceType === 'GROUP' ? 'primary' : 'neutral'">
                          {{ u.balanceType === 'GROUP' ? 'Групповой' : 'Личный' }}
                        </nrg-badge>
                        @if (u.tariffLabel) {
                          <nrg-badge>{{ u.tariffLabel }}</nrg-badge>
                        }
                      </div>
                      <span class="nrg-mono-sm nrg-text-muted">
                        {{ u.joinedAt | localDate: 'date' }}
                      </span>
                    </div>

                    <div class="usr-highlight">
                      <div>
                        <span class="nrg-label-sm nrg-text-secondary">Прибыль</span>
                        <div
                          class="nrg-mono-md usr-strong"
                          [class.nrg-text-profit]="u.profitSun >= 0"
                          [class.nrg-text-loss]="u.profitSun < 0"
                        >
                          {{ u.profitSun | trx: true }} TRX
                        </div>
                      </div>
                      <div class="usr-highlight__sep">
                        <span class="nrg-label-sm nrg-text-secondary">Баланс</span>
                        <div class="nrg-mono-md usr-strong">
                          {{ u.availableBalanceSun | trx }} TRX
                        </div>
                      </div>
                    </div>

                    <div class="usr-mini-grid">
                      <div>
                        <span class="nrg-label-sm nrg-text-muted">Доход</span>
                        <div class="nrg-mono-sm">{{ u.incomeSun | trx }} TRX</div>
                      </div>
                      <div>
                        <span class="nrg-label-sm nrg-text-muted">Комиссия ITRX</span>
                        <div class="nrg-mono-sm">{{ u.providerFeeSun | trx }} TRX</div>
                      </div>
                      <div>
                        <span class="nrg-label-sm nrg-text-muted">Реф. отчисления</span>
                        <div class="nrg-mono-sm">{{ u.refCommissionSun | trx }} TRX</div>
                      </div>
                      <div>
                        <span class="nrg-label-sm nrg-text-muted">Реферер</span>
                        <div class="nrg-mono-sm nrg-text-primary nrg-truncate">
                          {{ u.referrerUsername ? '@' + u.referrerUsername : '—' }}
                        </div>
                      </div>
                    </div>
                  </div>
                </nrg-card>
              }
            </div>

            <!-- Desktop Table -->
            <div class="nrg-desktop-only">
              <nrg-data-table>
                <table>
                  <thead>
                    <tr>
                      <th>Группа / Логин</th>
                      <th>Тип</th>
                      <th>Тариф</th>
                      <th>Рег.</th>
                      <th class="num">Прибыль</th>
                      <th class="num">Баланс</th>
                      <th class="num">Доход</th>
                      <th class="num">Комиссия ITRX</th>
                      <th class="num">Реф. отчисл.</th>
                      <th class="num">Ручные</th>
                      <th>Реферер</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (u of pp.items; track u.balanceId) {
                      <tr>
                        <td class="usr-strong">{{ formatProfitName(u) }}</td>
                        <td>
                          <nrg-badge [tone]="u.balanceType === 'GROUP' ? 'primary' : 'neutral'">
                            {{ u.balanceType === 'GROUP' ? 'Групповой' : 'Личный' }}
                          </nrg-badge>
                        </td>
                        <td class="nrg-text-secondary">{{ u.tariffLabel || '—' }}</td>
                        <td class="nrg-mono-sm nrg-text-muted">{{ u.joinedAt | localDate: 'date' }}</td>
                        <td
                          class="num usr-strong"
                          [class.nrg-text-profit]="u.profitSun >= 0"
                          [class.nrg-text-loss]="u.profitSun < 0"
                        >
                          {{ u.profitSun | trx: true }}
                        </td>
                        <td class="num">{{ u.availableBalanceSun | trx }}</td>
                        <td class="num nrg-text-secondary">{{ u.incomeSun | trx }}</td>
                        <td class="num nrg-text-secondary">{{ u.providerFeeSun | trx }}</td>
                        <td class="num nrg-text-secondary">{{ u.refCommissionSun | trx }}</td>
                        <td class="num nrg-text-secondary">{{ u.manualChangesSun | trx }}</td>
                        <td class="nrg-mono-sm nrg-text-primary">
                          {{ u.referrerUsername ? '@' + u.referrerUsername : '—' }}
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              </nrg-data-table>
            </div>

            <nrg-pagination
              [page]="pp.page"
              [totalPages]="pp.totalPages"
              [totalElements]="pp.totalElements"
              (pageChange)="page.set($event)"
            />
          }
        }
      }

      <!-- TAB 2: REFERRAL TREE -->
      @if (activeTab() === 'tree') {
        @if (loading() && referralTree().length === 0) {
          <nrg-skeleton [count]="3" [height]="140" />
        } @else if (referralTree().length === 0) {
          <nrg-empty-state icon="account_tree" title="Реферальных связей не найдено" />
        } @else {
          <div class="usr-tree-grid">
            @for (node of referralTree(); track node.referrerId + node.programLabel) {
              <nrg-card surface="low" padding="md">
                <div class="usr-tree-card">
                  <div class="usr-card__head">
                    <div class="usr-tree-card__title">
                      <span class="material-symbols-outlined nrg-text-primary">account_tree</span>
                      <span class="nrg-title-md nrg-truncate">
                        {{ node.referrerUsername ? '@' + node.referrerUsername : (node.referrerFirstName || 'ID ' + node.referrerId) }}
                      </span>
                    </div>
                    <nrg-badge tone="success">{{ node.programLabel }}</nrg-badge>
                  </div>

                  <div class="usr-tree-kpis">
                    <div>
                      <span class="nrg-label-sm nrg-text-muted">В ожидании</span>
                      <div class="nrg-mono-sm">{{ node.pendingCommissionSun | trx }} TRX</div>
                    </div>
                    <div class="usr-highlight__sep">
                      <span class="nrg-label-sm nrg-text-muted">За период</span>
                      <div class="nrg-mono-sm nrg-text-profit">{{ node.paidPeriodSun | trx }} TRX</div>
                    </div>
                    <div class="usr-highlight__sep">
                      <span class="nrg-label-sm nrg-text-muted">Всего</span>
                      <div class="nrg-mono-sm">{{ node.paidAllSun | trx }} TRX</div>
                    </div>
                  </div>

                  @if (node.referrals.length > 0) {
                    <div class="usr-ref-chips">
                      @for (child of node.referrals; track child.balanceId) {
                        <span class="usr-ref-chip nrg-mono-sm">{{ child.label }}</span>
                      }
                    </div>
                  }
                </div>
              </nrg-card>
            }
          </div>
        }
      }

      <!-- TAB 3: REFERRAL PAYOUTS -->
      @if (activeTab() === 'payouts') {
        @if (loading() && !payoutsPage()) {
          <nrg-skeleton [count]="4" [height]="56" />
        } @else if (payoutsPage(); as pp) {
          @if (pp.items.length === 0) {
            <nrg-empty-state icon="payments" title="Реферальных выплат не найдено" />
          } @else {
            <nrg-card surface="low" padding="none">
              <div class="usr-payout-list">
                @for (p of pp.items; track p.id) {
                  <div class="usr-payout-row">
                    <div class="usr-payout-row__left">
                      <span class="nrg-mono-sm usr-strong">
                        {{ p.username ? '@' + p.username : 'Без логина' }}
                        @if (p.firstName) {
                          <span class="nrg-text-secondary"> ({{ p.firstName }})</span>
                        }
                      </span>
                      <span class="nrg-mono-sm nrg-text-muted">{{ p.createdAt | localDate: 'full' }}</span>
                    </div>
                    <span class="nrg-mono-md usr-strong nrg-text-profit">
                      +{{ p.amountSun | trx }} TRX
                    </span>
                  </div>
                }
              </div>
            </nrg-card>

            <nrg-pagination
              [page]="pp.page"
              [totalPages]="pp.totalPages"
              [totalElements]="pp.totalElements"
              (pageChange)="page.set($event)"
            />
          }
        }
      }

      <!-- TAB 4: USERS WITHOUT REFERRAL PROGRAM -->
      @if (activeTab() === 'unassigned') {
        @if (withoutRef().length === 0) {
          <nrg-empty-state
            icon="check_circle"
            title="У всех пользователей назначена реферальная программа"
          />
        } @else {
          <div class="usr-cards">
            @for (u of withoutRef(); track u.telegramId) {
              <nrg-card surface="low" tone="alert" padding="md">
                <div class="usr-unassigned">
                  <div>
                    <div class="nrg-title-md">
                      {{ u.username ? '@' + u.username : 'Без логина' }}
                      @if (u.firstName) {
                        <span class="nrg-text-secondary"> ({{ u.firstName }})</span>
                      }
                    </div>
                    <div class="nrg-mono-sm nrg-text-muted">
                      balance_id: {{ u.balanceId ?? '—' }} • group_balance_id: {{ u.groupBalanceId ?? '—' }}
                    </div>
                  </div>
                  <nrg-copy-chip
                    [value]="String(u.telegramId)"
                    [head]="12"
                    [tail]="4"
                    toastLabel="Telegram ID скопирован"
                  />
                </div>
              </nrg-card>
            }
          </div>
        }
      }
    </div>
  `,
  styles: `
    .usr-page {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }

    .usr-alert {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 10px;
    }

    .usr-alert__left {
      display: flex;
      align-items: flex-start;
      gap: 8px;
      min-width: 0;
    }

    .usr-alert__icon {
      color: var(--nrg-secondary);
      font-size: 20px;
      flex-shrink: 0;
    }

    .usr-alert__text {
      min-width: 0;
    }

    .usr-alert__title,
    .usr-alert__meta {
      margin: 0;
    }

    .usr-alert__btn {
      padding: 6px 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-border);
      color: var(--nrg-primary);
    }

    .usr-search-wrap {
      position: relative;
    }

    .usr-search-icon {
      position: absolute;
      left: 10px;
      top: 50%;
      transform: translateY(-50%);
      font-size: 18px;
      color: var(--nrg-outline);
      pointer-events: none;
    }

    .usr-search-input {
      padding-left: 34px;
    }

    .usr-cards {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .usr-card {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .usr-card__head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }

    .usr-card__tags {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 6px;
      min-width: 0;
    }

    .usr-highlight {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
      padding: 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-lowest);
      border: 1px solid var(--nrg-border-subtle);
    }

    .usr-highlight__sep {
      border-left: 1px solid var(--nrg-border-subtle);
      padding-left: 10px;
    }

    .usr-strong {
      font-weight: 600;
    }

    .usr-mini-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 8px 12px;
    }

    .usr-tree-grid {
      display: grid;
      grid-template-columns: 1fr;
      gap: 10px;
    }

    @media (min-width: 900px) {
      .usr-tree-grid {
        grid-template-columns: 1fr 1fr;
      }
    }

    .usr-tree-card {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .usr-tree-card__title {
      display: flex;
      align-items: center;
      gap: 8px;
      min-width: 0;
    }

    .usr-tree-kpis {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 8px;
      padding: 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-lowest);
      border: 1px solid var(--nrg-border-subtle);
    }

    .usr-ref-chips {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
    }

    .usr-ref-chip {
      padding: 3px 8px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-border-subtle);
      color: var(--nrg-on-surface-variant);
    }

    .usr-payout-list {
      display: flex;
      flex-direction: column;
    }

    .usr-payout-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      padding: 12px 14px;
      border-bottom: 1px solid var(--nrg-border-subtle);
    }

    .usr-payout-row:last-child {
      border-bottom: none;
    }

    .usr-payout-row__left {
      display: flex;
      flex-direction: column;
      gap: 2px;
      min-width: 0;
    }

    .usr-unassigned {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 10px;
    }
  `,
})
export class UsersPageComponent {
  private readonly api = inject(DashboardApiService);
  readonly filterState = inject(FilterStateService);
  protected readonly String = String;

  readonly activeTab = signal<UsersTab>('profit');
  readonly searchInput = signal('');
  readonly debouncedSearch = signal('');
  readonly page = linkedSignal(() => {
    this.filterState.criteria();
    this.activeTab();
    this.debouncedSearch();
    return 0;
  });
  readonly loading = signal(true);

  readonly counts = signal<UsersCounts | null>(null);
  readonly profitPage = signal<PageResponse<UserProfitItem> | null>(null);
  readonly referralTree = signal<ReferralTreeNode[]>([]);
  readonly payoutsPage = signal<PageResponse<ReferralPayoutItem> | null>(null);
  readonly withoutRef = signal<UserWithoutReferral[]>([]);

  private debounceTimer: ReturnType<typeof setTimeout> | null = null;

  readonly tabs = computed<NrgTabItem[]>(() => {
    const c = this.counts();
    return [
      { id: 'profit', label: 'Прибыль', count: c ? c.balances : null },
      { id: 'tree', label: 'Реф. дерево', count: c ? c.referralsTotal : null },
      { id: 'payouts', label: 'Выплаты', count: c ? c.payouts.toLocaleString('en-US') : null },
      { id: 'unassigned', label: 'Без реф.', count: c ? c.withoutReferral : this.withoutRef().length },
    ];
  });

  constructor() {
    this.api.getUsersWithoutReferral().subscribe({
      next: (list) => this.withoutRef.set(list),
    });

    effect(() => {
      const fromUtc = this.filterState.fromUtc();
      const toUtc = this.filterState.toUtc();
      this.api.getUsersCounts(fromUtc, toUtc).subscribe({
        next: (c) => this.counts.set(c),
      });
    });

    effect(() => {
      const c = this.filterState.criteria();
      const fromUtc = this.filterState.fromUtc();
      const toUtc = this.filterState.toUtc();
      const tab = this.activeTab();
      const q = this.debouncedSearch();
      const p = this.page();

      if (tab === 'unassigned') {
        this.api.getUsersWithoutReferral().subscribe({
          next: (list) => this.withoutRef.set(list),
        });
        return;
      }

      this.loading.set(true);
      if (tab === 'profit') {
        this.api
          .getUserProfitability({
            fromUtc,
            toUtc,
            loginsOrGroups: c.loginsOrGroups,
            firstName: c.firstName,
            balanceType: c.balanceType,
            q,
            page: p,
            size: 25,
          })
          .subscribe({
            next: (res) => {
              this.profitPage.set(res);
              this.loading.set(false);
            },
            error: () => this.loading.set(false),
          });
      } else if (tab === 'tree') {
        this.api.getReferralTree({ fromUtc, toUtc, q }).subscribe({
          next: (list) => {
            this.referralTree.set(list);
            this.loading.set(false);
          },
          error: () => this.loading.set(false),
        });
      } else {
        this.api.getReferralPayouts({ fromUtc, toUtc, q, page: p, size: 25 }).subscribe({
          next: (res) => {
            this.payoutsPage.set(res);
            this.loading.set(false);
          },
          error: () => this.loading.set(false),
        });
      }
    });
  }

  onTabChange(tab: string): void {
    this.activeTab.set(tab as UsersTab);
    this.page.set(0);
  }

  onSearchChange(val: string): void {
    this.searchInput.set(val);
    if (this.debounceTimer) clearTimeout(this.debounceTimer);
    this.debounceTimer = setTimeout(() => {
      this.page.set(0);
      this.debouncedSearch.set(val.trim());
    }, 300);
  }

  formatProfitName(u: UserProfitItem): string {
    if (u.balanceType === 'GROUP') {
      return u.loginOrGroup;
    }
    const base = u.username ? `@${u.username}` : u.loginOrGroup;
    return u.firstName && base !== u.firstName ? `${base} (${u.firstName})` : base;
  }
}
