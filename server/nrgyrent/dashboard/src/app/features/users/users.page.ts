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
  SortDirection,
  UserProfitItem,
  UserProfitSortField,
  UsersCounts,
  UserWithoutReferral,
} from '../../core/models/dashboard.models';
import { LocalDatePipe } from '../../core/pipes/local-date.pipe';
import { TrxPipe } from '../../core/pipes/trx.pipe';
import { DashboardApiService } from '../../core/services/dashboard-api.service';
import { FilterStateService } from '../../core/services/filter-state.service';
import { SortStateService } from '../../core/services/sort-state.service';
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

interface ProfitSortOption {
  value: UserProfitSortField;
  label: string;
  defaultDir: SortDirection;
}

const PROFIT_SORT_OPTIONS: readonly ProfitSortOption[] = [
  { value: 'profit', label: 'Прибыль', defaultDir: 'desc' },
  { value: 'joinedAt', label: 'Дата регистрации', defaultDir: 'desc' },
  { value: 'referrer', label: 'Реферер', defaultDir: 'asc' },
  { value: 'login', label: 'Логин', defaultDir: 'asc' },
  { value: 'groupName', label: 'Группа', defaultDir: 'asc' },
  { value: 'loginOrGroup', label: 'Группа / Логин', defaultDir: 'asc' },
  { value: 'name', label: 'Имя', defaultDir: 'asc' },
  { value: 'tariff', label: 'Тариф', defaultDir: 'asc' },
  { value: 'availableBalance', label: 'Доступно на балансе', defaultDir: 'desc' },
  { value: 'income', label: 'Доход', defaultDir: 'desc' },
  { value: 'providerFee', label: 'Комиссия ITRX', defaultDir: 'desc' },
  { value: 'refCommission', label: 'Реф. отчисления', defaultDir: 'desc' },
  { value: 'manualChanges', label: 'Ручные изменения', defaultDir: 'desc' },
  { value: 'balanceType', label: 'Тип баланса', defaultDir: 'asc' },
];

export const USERS_PROFIT_SORT_KEY = 'users.profit';
const PROFIT_SORT_FIELDS: readonly UserProfitSortField[] = PROFIT_SORT_OPTIONS.map((o) => o.value);

interface ProfitTableColumn {
  field: UserProfitSortField;
  label: string;
  numeric?: boolean;
}

const PROFIT_TABLE_COLUMNS: readonly ProfitTableColumn[] = [
  { field: 'loginOrGroup', label: 'Группа / Логин' },
  { field: 'name', label: 'Имя' },
  { field: 'balanceType', label: 'Тип' },
  { field: 'tariff', label: 'Тариф' },
  { field: 'joinedAt', label: 'Рег.' },
  { field: 'profit', label: 'Прибыль', numeric: true },
  { field: 'availableBalance', label: 'Баланс', numeric: true },
  { field: 'income', label: 'Доход', numeric: true },
  { field: 'providerFee', label: 'Комиссия ITRX', numeric: true },
  { field: 'refCommission', label: 'Реф. отчисл.', numeric: true },
  { field: 'manualChanges', label: 'Ручные', numeric: true },
  { field: 'referrer', label: 'Реферер' },
];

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

      @if (activeTab() !== 'unassigned') {
        <div class="usr-controls">
          <div class="usr-search-wrap">
            <span class="material-symbols-outlined usr-search-icon" aria-hidden="true">search</span>
            <input
              type="search"
              name="usersSearch"
              aria-label="Поиск пользователей"
              autocomplete="off"
              class="nrg-input usr-search-input"
              placeholder="Поиск по @логину, имени, группе или рефереру..."
              [ngModel]="searchInput()"
              (ngModelChange)="onSearchChange($event)"
            />
          </div>

          @if (activeTab() === 'profit') {
            <div class="usr-sort-bar">
              <div class="usr-sort-select-wrap">
                <span class="material-symbols-outlined usr-sort-select-icon" aria-hidden="true">swap_vert</span>
                <label class="nrg-sr-only" for="usr-sort-by">Сортировка</label>
                <select
                  id="usr-sort-by"
                  name="usersSortBy"
                  class="nrg-input usr-sort-select"
                  [ngModel]="sortBy()"
                  (ngModelChange)="onSortSelect($event)"
                >
                  @for (opt of sortOptions; track opt.value) {
                    <option [value]="opt.value">{{ opt.label }}</option>
                  }
                </select>
              </div>

              <button
                type="button"
                class="usr-sort-dir-btn"
                [attr.aria-label]="sortDir() === 'asc' ? 'Сортировка по возрастанию, переключить на убывание' : 'Сортировка по убыванию, переключить на возрастание'"
                [title]="sortDir() === 'asc' ? 'По возрастанию' : 'По убыванию'"
                (click)="toggleSortDir()"
              >
                <span class="material-symbols-outlined usr-sort-dir-icon" aria-hidden="true">
                  {{ sortDir() === 'asc' ? 'arrow_upward' : 'arrow_downward' }}
                </span>
                <span class="nrg-label-sm">{{ sortDir() === 'asc' ? 'Возр.' : 'Убыв.' }}</span>
              </button>
            </div>
          }
        </div>
      }

      <div class="nrg-sr-only" role="status" aria-live="polite">{{ sortAnnouncement() }}</div>

      <!-- TAB 1: PROFITABILITY -->
      @if (activeTab() === 'profit') {
        @if (loading() && !profitPage()) {
          <nrg-skeleton [count]="4" [height]="136" />
        } @else if (profitPage(); as pp) {
          @if (pp.items.length === 0) {
            <nrg-empty-state icon="group" title="Пользователи не найдены" />
          } @else {
            <!-- Mobile Cards -->
            <div class="nrg-mobile-only usr-cards" [class.usr-data-loading]="loading()">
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
            <div class="nrg-desktop-only" [class.usr-data-loading]="loading()">
              <nrg-data-table ariaLabel="Прибыль по пользователям">
                <table>
                  <caption class="nrg-sr-only">Прибыль по пользователям</caption>
                  <thead>
                    <tr>
                      @for (col of tableColumns; track col.field) {
                        <th
                          scope="col"
                          [class.num]="col.numeric"
                          [attr.aria-sort]="columnAriaSort(col.field)"
                        >
                          <button
                            type="button"
                            class="usr-sort-th-btn"
                            [class.usr-sort-th-btn--num]="col.numeric"
                            aria-description="Сортировка"
                            (click)="onSortColumn(col.field)"
                          >
                            <span>{{ col.label }}</span>
                            <svg
                              class="usr-sort-chevron"
                              viewBox="0 0 10 14"
                              width="10"
                              height="14"
                              aria-hidden="true"
                            >
                              <path
                                class="usr-sort-chevron__up"
                                d="M5 1.5 8.5 5.5h-7L5 1.5Z"
                                fill="currentColor"
                              />
                              <path
                                class="usr-sort-chevron__down"
                                d="M5 12.5 1.5 8.5h7L5 12.5Z"
                                fill="currentColor"
                              />
                            </svg>
                          </button>
                        </th>
                      }
                    </tr>
                  </thead>
                  <tbody>
                    @for (u of pp.items; track u.balanceId) {
                      <tr>
                        <td class="usr-strong">{{ formatLoginOrGroup(u) }}</td>
                        <td class="nrg-text-secondary">{{ u.firstName || '—' }}</td>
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
        @if (loading() && withoutRef().length === 0) {
          <nrg-skeleton [count]="4" [height]="72" />
        } @else if (withoutRef().length === 0) {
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

    .usr-controls {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    @media (min-width: 768px) {
      .usr-controls {
        flex-direction: row;
        align-items: center;
      }
    }

    .usr-search-wrap {
      position: relative;
      flex: 1 1 auto;
      min-width: 0;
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

    .usr-sort-bar {
      display: flex;
      align-items: center;
      gap: 6px;
      flex-shrink: 0;
    }

    .usr-sort-select-wrap {
      position: relative;
      flex: 1 1 auto;
      min-width: 0;
    }

    @media (min-width: 768px) {
      .usr-sort-select-wrap {
        flex: 0 0 auto;
        min-width: 210px;
      }
    }

    .usr-sort-select-icon {
      position: absolute;
      left: 10px;
      top: 50%;
      transform: translateY(-50%);
      font-size: 18px;
      color: var(--nrg-outline);
      pointer-events: none;
    }

    .usr-sort-select {
      padding-left: 34px;
      padding-right: 28px;
      cursor: pointer;
    }

    .usr-sort-dir-btn {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      gap: 4px;
      min-height: var(--nrg-input-min-height);
      padding: 0 10px;
      border-radius: var(--nrg-radius-md);
      border: 1px solid var(--nrg-border);
      background: var(--nrg-surface-container);
      color: var(--nrg-on-surface);
      white-space: nowrap;
      flex-shrink: 0;
      transition:
        border-color var(--nrg-motion-fast),
        background-color var(--nrg-motion-fast),
        color var(--nrg-motion-fast);
    }

    .usr-sort-dir-btn:hover {
      background: var(--nrg-surface-high);
      border-color: var(--nrg-border-strong);
    }

    .usr-sort-dir-btn:focus-visible {
      outline: 2px solid var(--nrg-primary);
      outline-offset: 2px;
    }

    .usr-sort-dir-icon {
      font-size: 16px;
      color: var(--nrg-primary);
    }

    .usr-data-loading {
      opacity: 0.65;
      transition: opacity var(--nrg-motion-fast);
    }

    .usr-sort-th-btn {
      display: inline-flex;
      align-items: center;
      gap: 5px;
      width: 100%;
      min-height: 36px;
      padding: 10px 12px;
      border: none;
      background: transparent;
      color: inherit;
      font: inherit;
      letter-spacing: inherit;
      text-transform: inherit;
      text-align: left;
      transition:
        color var(--nrg-motion-fast),
        background-color var(--nrg-motion-fast);
    }

    .usr-sort-th-btn--num {
      justify-content: flex-end;
      text-align: right;
    }

    .usr-sort-th-btn:hover {
      color: var(--nrg-on-surface);
      background: rgba(38, 42, 51, 0.45);
    }

    .usr-sort-th-btn:focus-visible {
      outline: 2px solid var(--nrg-primary);
      outline-offset: -2px;
      color: var(--nrg-on-surface);
    }

    th[aria-sort] .usr-sort-th-btn {
      color: var(--nrg-primary);
    }

    .usr-sort-chevron {
      flex-shrink: 0;
      color: currentColor;
    }

    .usr-sort-chevron__up,
    .usr-sort-chevron__down {
      opacity: 0.3;
      transition: opacity var(--nrg-motion-fast);
    }

    .usr-sort-th-btn:hover .usr-sort-chevron__up,
    .usr-sort-th-btn:hover .usr-sort-chevron__down {
      opacity: 0.65;
    }

    th[aria-sort='ascending'] .usr-sort-chevron__up {
      opacity: 1;
    }

    th[aria-sort='ascending'] .usr-sort-chevron__down {
      opacity: 0.18;
    }

    th[aria-sort='descending'] .usr-sort-chevron__down {
      opacity: 1;
    }

    th[aria-sort='descending'] .usr-sort-chevron__up {
      opacity: 0.18;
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
  private readonly sortStore = inject(SortStateService);
  readonly filterState = inject(FilterStateService);
  protected readonly String = String;
  readonly sortOptions = PROFIT_SORT_OPTIONS;
  readonly tableColumns = PROFIT_TABLE_COLUMNS;

  private readonly sortPreference = this.sortStore.select<UserProfitSortField>({
    key: USERS_PROFIT_SORT_KEY,
    defaultSortBy: 'profit',
    defaultSortDir: 'desc',
    allowedFields: PROFIT_SORT_FIELDS,
  });

  readonly activeTab = signal<UsersTab>('profit');
  readonly searchInput = signal('');
  readonly debouncedSearch = signal('');
  readonly sortBy = computed(() => this.sortPreference().sortBy);
  readonly sortDir = computed(() => this.sortPreference().sortDir);
  readonly sortAnnouncement = signal('');
  readonly page = linkedSignal(() => {
    this.filterState.criteria();
    this.activeTab();
    this.debouncedSearch();
    this.sortBy();
    this.sortDir();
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
      { id: 'unassigned', label: 'Без реф.', count: c ? c.withoutReferral : null },
    ];
  });

  constructor() {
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

      this.loading.set(true);
      if (tab === 'unassigned') {
        this.api.getUsersWithoutReferral().subscribe({
          next: (list) => {
            this.withoutRef.set(list);
            this.loading.set(false);
          },
          error: () => this.loading.set(false),
        });
        return;
      }

      if (tab === 'profit') {
        const sortBy = this.sortBy();
        const sortDir = this.sortDir();
        this.api
          .getUserProfitability({
            fromUtc,
            toUtc,
            loginsOrGroups: c.loginsOrGroups,
            firstName: c.firstName,
            balanceType: c.balanceType,
            q,
            sortBy,
            sortDir,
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

  onSortSelect(field: string): void {
    const nextField = field as UserProfitSortField;
    const option = PROFIT_SORT_OPTIONS.find((o) => o.value === nextField);
    if (!option) {
      return;
    }
    const nextDir: SortDirection = option.defaultDir;
    this.sortStore.set(USERS_PROFIT_SORT_KEY, nextField, nextDir);
    this.announceSort(nextField, nextDir);
  }

  onSortColumn(field: UserProfitSortField): void {
    if (this.sortBy() === field) {
      const nextDir: SortDirection = this.sortDir() === 'asc' ? 'desc' : 'asc';
      this.sortStore.set(USERS_PROFIT_SORT_KEY, field, nextDir);
      this.announceSort(field, nextDir);
      return;
    }
    const option = PROFIT_SORT_OPTIONS.find((o) => o.value === field);
    const nextDir: SortDirection = option?.defaultDir ?? 'asc';
    this.sortStore.set(USERS_PROFIT_SORT_KEY, field, nextDir);
    this.announceSort(field, nextDir);
  }

  toggleSortDir(): void {
    const field = this.sortBy();
    const nextDir: SortDirection = this.sortDir() === 'asc' ? 'desc' : 'asc';
    this.sortStore.set(USERS_PROFIT_SORT_KEY, field, nextDir);
    this.announceSort(field, nextDir);
  }

  columnAriaSort(field: UserProfitSortField): 'ascending' | 'descending' | null {
    if (this.sortBy() !== field) {
      return null;
    }
    return this.sortDir() === 'asc' ? 'ascending' : 'descending';
  }

  formatLoginOrGroup(u: UserProfitItem): string {
    if (u.balanceType === 'GROUP') {
      return u.loginOrGroup;
    }
    if (u.username) {
      return `@${u.username}`;
    }
    return u.firstName ? '—' : u.loginOrGroup;
  }

  formatProfitName(u: UserProfitItem): string {
    if (u.balanceType === 'GROUP') {
      return u.loginOrGroup;
    }
    const base = u.username ? `@${u.username}` : u.loginOrGroup;
    return u.firstName && base !== u.firstName ? `${base} (${u.firstName})` : base;
  }

  private announceSort(field: UserProfitSortField, dir: SortDirection): void {
    const label = PROFIT_SORT_OPTIONS.find((o) => o.value === field)?.label ?? field;
    const dirLabel = dir === 'asc' ? 'по возрастанию' : 'по убыванию';
    this.sortAnnouncement.set(`Сортировка: ${label}, ${dirLabel}`);
  }
}
