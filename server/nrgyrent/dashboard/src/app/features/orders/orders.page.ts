import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  linkedSignal,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Subscription } from 'rxjs';
import {
  AutoDelegationSession,
  OrderItem,
  OrdersPageResponse,
} from '../../core/models/dashboard.models';
import { LocalDatePipe } from '../../core/pipes/local-date.pipe';
import { TrxPipe } from '../../core/pipes/trx.pipe';
import { DashboardApiService } from '../../core/services/dashboard-api.service';
import { FilterStateService } from '../../core/services/filter-state.service';
import { ToastService } from '../../core/services/toast.service';
import {
  NrgBadgeComponent,
  NrgButtonComponent,
  NrgCardComponent,
  NrgCopyChipComponent,
  NrgDataTableComponent,
  NrgEmptyStateComponent,
  NrgPaginationComponent,
  NrgSegmentedTabsComponent,
  NrgSkeletonComponent,
  NrgTabItem,
} from '../../ui';

type OrdersSubTab = 'all' | 'refunded' | 'autodelegation';

@Component({
  selector: 'nrg-orders-page',
  standalone: true,
  imports: [
    FormsModule,
    TrxPipe,
    LocalDatePipe,
    NrgCardComponent,
    NrgBadgeComponent,
    NrgButtonComponent,
    NrgCopyChipComponent,
    NrgSegmentedTabsComponent,
    NrgDataTableComponent,
    NrgPaginationComponent,
    NrgEmptyStateComponent,
    NrgSkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="ord-page">
      <nrg-segmented-tabs
        [tabs]="tabs()"
        [activeId]="activeTab()"
        (activeChange)="onTabChange($event)"
      />

      @if (activeTab() !== 'autodelegation') {
        <!-- Search, Export & Quick Filter Chips -->
        <div class="ord-controls">
          <div class="ord-search-row">
            <div class="ord-search-wrap">
              <span class="material-symbols-outlined ord-search-icon">search</span>
              <input
                type="search"
                name="ordersSearch"
                aria-label="Поиск заказов"
                autocomplete="off"
                class="nrg-input ord-search-input"
                placeholder="Поиск: № itrx.io, tx hash, @ник, имя..."
                [ngModel]="searchInput()"
                (ngModelChange)="onSearchChange($event)"
              />
            </div>

            <nrg-button
              variant="secondary"
              size="md"
              [loading]="exporting()"
              [disabled]="exporting()"
              title="Экспортировать все отфильтрованные заказы в Excel (.xlsx)"
              ariaLabel="Экспорт заказов в Excel"
              (clicked)="exportExcel()"
            >
              @if (!exporting()) {
                <span class="material-symbols-outlined ord-export-icon" aria-hidden="true">download</span>
              }
              <span><span class="ord-export-label-full">Экспорт в </span>Excel</span>
            </nrg-button>
          </div>

          <div class="ord-chips nrg-no-scrollbar">
            <button
              type="button"
              class="ord-chip nrg-label-sm"
              (click)="filterState.openSheet()"
            >
              <span class="material-symbols-outlined ord-chip__icon">calendar_today</span>
              <span>{{ filterState.periodLabel() }}</span>
            </button>

            <button
              type="button"
              class="ord-chip nrg-label-sm"
              [class.ord-chip--active]="filterState.criteria().loginsOrGroups.length > 0"
              (click)="filterState.openSheet()"
            >
              <span class="material-symbols-outlined ord-chip__icon">group</span>
              <span>
                {{
                  filterState.criteria().loginsOrGroups.length
                    ? filterState.criteria().loginsOrGroups.join(', ')
                    : 'Логин/Группа'
                }}
              </span>
            </button>

            <button
              type="button"
              class="ord-chip nrg-label-sm"
              [class.ord-chip--active]="!!filterState.criteria().provider"
              (click)="cycleProvider()"
            >
              <span>Провайдер: {{ filterState.criteria().provider || 'Все' }}</span>
              <span class="material-symbols-outlined ord-chip__icon">expand_more</span>
            </button>

            <button
              type="button"
              class="ord-chip nrg-label-sm"
              [class.ord-chip--active]="!!filterState.criteria().balanceType"
              (click)="cycleBalanceType()"
            >
              <span>
                Баланс:
                {{
                  filterState.criteria().balanceType === 'GROUP'
                    ? 'Групповой'
                    : filterState.criteria().balanceType === 'INDIVIDUAL'
                      ? 'Личный'
                      : 'Все'
                }}
              </span>
              <span class="material-symbols-outlined ord-chip__icon">expand_more</span>
            </button>
          </div>
        </div>

        @if (loading() && !ordersResp()) {
          <nrg-skeleton [count]="4" [height]="112" />
        } @else if (ordersResp(); as resp) {
          @if (resp.page.items.length === 0) {
            <nrg-empty-state
              icon="receipt_long"
              title="Заказы не найдены"
              description="Попробуйте расширить период или сбросить фильтры."
            />
          } @else {
            <!-- Mobile Order Cards -->
            <div class="nrg-mobile-only ord-card-list">
              @for (o of resp.page.items; track o.id) {
                <nrg-card
                  surface="container"
                  [tone]="o.orderStatus === 'REFUNDED' ? 'alert' : 'default'"
                  [interactive]="true"
                  (click)="inspect(o)"
                >
                  <div class="ord-card">
                    <div class="ord-card__top">
                      <div class="ord-card__id-block">
                        <div class="ord-card__id-row">
                          <span class="nrg-mono-md ord-card__id">#{{ o.id.toLocaleString('en-US') }}</span>
                          <nrg-badge [tone]="statusTone(o.orderStatus)">{{ o.orderStatus }}</nrg-badge>
                        </div>
                        <p class="nrg-body-sm nrg-text-secondary nrg-truncate ord-card__user">
                          {{ formatUser(o) }}
                        </p>
                      </div>
                      <span class="nrg-mono-sm nrg-text-muted ord-card__date">
                        {{ o.createdAt | localDate: 'short' }}
                      </span>
                    </div>

                    <div class="ord-card__tags">
                      <span class="nrg-mono-sm ord-energy-pill">
                        {{ (o.energyAmount ?? 0).toLocaleString('en-US') }} • {{ o.txAmount ?? 1 }} транз.
                      </span>
                      @if (o.energyProvider) {
                        <nrg-badge tone="primary">{{ o.energyProvider }}</nrg-badge>
                      }
                      @if (o.tariffLabel) {
                        <nrg-badge>{{ o.tariffLabel }}</nrg-badge>
                      }
                      <nrg-badge>{{ o.balanceType === 'GROUP' ? 'Групповой' : 'Личный' }}</nrg-badge>
                    </div>

                    <div class="ord-card__finance nrg-mono-sm">
                      <div>
                        <span class="nrg-text-secondary">
                          {{ o.orderStatus === 'REFUNDED' ? 'Возврат:' : 'Доход:' }}
                        </span>
                        <span [class.nrg-text-loss]="o.orderStatus === 'REFUNDED'">
                          {{ o.sunAmount | trx }} TRX
                        </span>
                      </div>
                      <div class="ord-right">
                        <span class="nrg-text-secondary">Комиссия: </span>
                        <span>{{ o.providerFeeSun | trx }} TRX</span>
                      </div>
                      <div>
                        <span class="nrg-text-secondary">Реф: </span>
                        <span>{{ o.refCommissionSun | trx }}</span>
                      </div>
                      <div class="ord-right">
                        <span class="nrg-text-secondary">Прибыль: </span>
                        <span
                          class="ord-profit"
                          [class.nrg-text-profit]="o.profitSun >= 0"
                          [class.nrg-text-loss]="o.profitSun < 0"
                        >
                          {{ o.profitSun | trx: true }} TRX
                        </span>
                      </div>
                    </div>

                    @if (o.depositAddress) {
                      <div class="ord-card__wallet">
                        <span class="nrg-label-sm nrg-text-secondary">Кошелёк пополнения</span>
                        <nrg-copy-chip
                          [value]="o.depositAddress"
                          [head]="6"
                          [tail]="6"
                          [externalUrl]="'https://tronscan.org/#/address/' + o.depositAddress"
                        />
                      </div>
                    }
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
                      <th>ID</th>
                      <th>Дата</th>
                      <th>Клиент</th>
                      <th>Баланс</th>
                      <th>Провайдер</th>
                      <th>Энергия</th>
                      <th>Тариф</th>
                      <th class="num">Сумма</th>
                      <th class="num">Комиссия</th>
                      <th class="num">Реф.</th>
                      <th class="num">Прибыль</th>
                      <th>Статус</th>
                      <th>Получатель</th>
                      <th>Кошелёк пополнения</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (o of resp.page.items; track o.id) {
                      <tr class="clickable" (click)="inspect(o)">
                        <td class="nrg-mono-sm nrg-text-primary">#{{ o.id }}</td>
                        <td class="nrg-mono-sm nrg-text-muted">{{ o.createdAt | localDate: 'short' }}</td>
                        <td>{{ formatUser(o) }}</td>
                        <td>
                          <nrg-badge [tone]="o.balanceType === 'GROUP' ? 'primary' : 'neutral'">
                            {{ o.balanceType === 'GROUP' ? (o.balanceLabel || 'Групповой') : 'Личный' }}
                          </nrg-badge>
                        </td>
                        <td>
                          @if (o.energyProvider) {
                            <nrg-badge tone="primary">{{ o.energyProvider }}</nrg-badge>
                          } @else {
                            <span class="nrg-text-muted">—</span>
                          }
                        </td>
                        <td class="nrg-mono-sm">
                          {{ (o.energyAmount ?? 0).toLocaleString('en-US') }} ({{ o.txAmount ?? 1 }})
                        </td>
                        <td class="nrg-text-secondary">{{ o.tariffLabel || '—' }}</td>
                        <td class="num">{{ o.sunAmount | trx }}</td>
                        <td class="num nrg-text-secondary">{{ o.providerFeeSun | trx }}</td>
                        <td class="num nrg-text-secondary">{{ o.refCommissionSun | trx }}</td>
                        <td
                          class="num"
                          [class.nrg-text-profit]="o.profitSun >= 0"
                          [class.nrg-text-loss]="o.profitSun < 0"
                        >
                          {{ o.profitSun | trx: true }}
                        </td>
                        <td>
                          <nrg-badge [tone]="statusTone(o.orderStatus)">{{ o.orderStatus }}</nrg-badge>
                        </td>
                        <td>
                          <nrg-copy-chip
                            [value]="o.receiveAddress"
                            [externalUrl]="o.receiveAddress ? 'https://tronscan.org/#/address/' + o.receiveAddress : null"
                          />
                        </td>
                        <td>
                          <nrg-copy-chip
                            [value]="o.depositAddress"
                            [externalUrl]="o.depositAddress ? 'https://tronscan.org/#/address/' + o.depositAddress : null"
                          />
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              </nrg-data-table>
            </div>

            <nrg-pagination
              [page]="resp.page.page"
              [totalPages]="resp.page.totalPages"
              [totalElements]="resp.page.totalElements"
              (pageChange)="page.set($event)"
            />
          }
        }

        <!-- Active Auto-Delegation Preview Strip on All Tab (matching Stitch) -->
        @if (activeTab() === 'all' && sessions().length > 0) {
          <section class="ord-auto-preview">
            <div class="ord-auto-preview__head">
              <h2 class="nrg-title-md ord-auto-preview__title">
                Активные сессии автоделегации • {{ sessions().length }}
              </h2>
              <button
                type="button"
                class="ord-link-btn nrg-label-sm"
                (click)="onTabChange('autodelegation')"
              >
                Все {{ sessions().length }} →
              </button>
            </div>
            <div class="ord-sessions-grid">
              @for (s of sessions().slice(0, 4); track s.id) {
                <nrg-card surface="container" padding="md">
                  <div class="ord-session-card">
                    <div class="ord-session-card__left">
                      <div class="ord-session-card__top">
                        <span class="nrg-mono-md ord-session-card__id">#{{ s.id }}</span>
                        @if (s.energyProvider) {
                          <nrg-badge tone="primary">{{ s.energyProvider }}</nrg-badge>
                        }
                        <span class="nrg-body-sm nrg-text-secondary nrg-truncate">
                          {{ s.username ? '@' + s.username : s.userDisplay }}
                        </span>
                      </div>
                      <span class="nrg-label-sm nrg-text-muted">
                        С {{ s.createdAt | localDate: 'full' }}
                      </span>
                    </div>
                    <nrg-copy-chip
                      [value]="s.address"
                      [externalUrl]="'https://tronscan.org/#/address/' + s.address"
                    />
                  </div>
                </nrg-card>
              }
            </div>
          </section>
        }
      } @else {
        <!-- Auto-Delegation Full Tab -->
        @if (sessionsLoading() && sessions().length === 0) {
          <nrg-skeleton [count]="3" [height]="76" />
        } @else if (sessions().length === 0) {
          <nrg-empty-state
            icon="bolt"
            title="Нет активных сессий автоделегации"
            description="Когда пользователи включат автопополнение энергии, сессии появятся здесь."
          />
        } @else {
          <div class="ord-sessions-grid">
            @for (s of sessions(); track s.id) {
              <nrg-card surface="container" padding="md">
                <div class="ord-session-card">
                  <div class="ord-session-card__left">
                    <div class="ord-session-card__top">
                      <span class="nrg-mono-md ord-session-card__id">#{{ s.id }}</span>
                      @if (s.energyProvider) {
                        <nrg-badge tone="primary">{{ s.energyProvider }}</nrg-badge>
                      }
                      <span class="nrg-body-sm nrg-text-secondary nrg-truncate">
                        {{ s.username ? '@' + s.username : s.userDisplay }}
                      </span>
                    </div>
                    <span class="nrg-label-sm nrg-text-muted">
                      Начало: {{ s.createdAt | localDate: 'full' }}
                    </span>
                  </div>
                  <nrg-copy-chip
                    [value]="s.address"
                    [externalUrl]="'https://tronscan.org/#/address/' + s.address"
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
    .ord-page {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }

    .ord-controls {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    .ord-search-row {
      display: flex;
      align-items: center;
      gap: 8px;
    }

    .ord-search-wrap {
      position: relative;
      flex: 1;
      min-width: 0;
    }

    .ord-export-icon {
      font-size: 16px;
    }

    .ord-export-label-full {
      display: none;
    }

    @media (min-width: 640px) {
      .ord-export-label-full {
        display: inline;
      }
    }

    .ord-search-icon {
      position: absolute;
      left: 10px;
      top: 50%;
      transform: translateY(-50%);
      font-size: 18px;
      color: var(--nrg-outline);
      pointer-events: none;
    }

    .ord-search-input {
      padding-left: 34px;
    }

    .ord-chips {
      display: flex;
      align-items: center;
      gap: 8px;
      overflow-x: auto;
      padding-bottom: 2px;
    }

    .ord-chip {
      display: inline-flex;
      align-items: center;
      gap: 5px;
      padding: 6px 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-border);
      color: var(--nrg-on-surface-variant);
      white-space: nowrap;
      flex-shrink: 0;
      transition: all var(--nrg-motion-fast);
    }

    .ord-chip:hover {
      border-color: var(--nrg-primary-border);
      color: var(--nrg-on-surface);
    }

    .ord-chip--active {
      border-color: var(--nrg-primary-container);
      background: var(--nrg-primary-soft);
      color: var(--nrg-primary);
    }

    .ord-chip__icon {
      font-size: 14px;
    }

    .ord-card-list {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .ord-card {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .ord-card__top {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: 8px;
    }

    .ord-card__id-block {
      min-width: 0;
      flex: 1;
    }

    .ord-card__id-row {
      display: flex;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
    }

    .ord-card__id {
      font-weight: 600;
    }

    .ord-card__user {
      margin: 2px 0 0;
    }

    .ord-card__date {
      flex-shrink: 0;
    }

    .ord-card__tags {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 6px;
    }

    .ord-energy-pill {
      padding: 2px 8px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
    }

    .ord-card__finance {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 4px 10px;
      padding: 8px 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-low);
      border: 1px solid var(--nrg-border-subtle);
    }

    .ord-right {
      text-align: right;
    }

    .ord-profit {
      font-weight: 600;
    }

    .ord-card__wallet {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      padding-top: 2px;
    }

    .ord-auto-preview {
      display: flex;
      flex-direction: column;
      gap: 10px;
      padding-top: 6px;
    }

    .ord-auto-preview__head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }

    .ord-auto-preview__title {
      margin: 0;
    }

    .ord-link-btn {
      background: none;
      border: none;
      color: var(--nrg-primary);
      padding: 2px 4px;
    }

    .ord-link-btn:hover {
      text-decoration: underline;
    }

    .ord-sessions-grid {
      display: grid;
      grid-template-columns: 1fr;
      gap: 10px;
    }

    @media (min-width: 768px) {
      .ord-sessions-grid {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
    }

    .ord-session-card {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 10px;
      min-width: 0;
    }

    .ord-session-card__left {
      display: flex;
      flex-direction: column;
      gap: 4px;
      min-width: 0;
    }

    .ord-session-card__top {
      display: flex;
      align-items: center;
      gap: 8px;
      min-width: 0;
    }

    .ord-session-card__id {
      font-weight: 600;
      flex-shrink: 0;
    }
  `,
})
export class OrdersPageComponent {
  private readonly api = inject(DashboardApiService);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  readonly filterState = inject(FilterStateService);

  readonly activeTab = signal<OrdersSubTab>('all');
  readonly searchInput = signal('');
  readonly debouncedSearch = signal('');
  readonly page = linkedSignal(() => {
    this.filterState.criteria();
    this.activeTab();
    this.debouncedSearch();
    return 0;
  });
  readonly loading = signal(true);
  readonly exporting = signal(false);
  readonly ordersResp = signal<OrdersPageResponse | null>(null);
  readonly sessions = signal<AutoDelegationSession[]>([]);
  readonly sessionsLoading = signal(true);

  private debounceTimer: ReturnType<typeof setTimeout> | null = null;
  private exportSub: Subscription | null = null;

  readonly tabs = computed<NrgTabItem[]>(() => {
    const counts = this.ordersResp()?.counts;
    return [
      { id: 'all', label: 'Все', count: counts ? counts.all.toLocaleString('en-US') : null },
      { id: 'refunded', label: 'Возмещенные', count: counts ? counts.refunded : null },
      {
        id: 'autodelegation',
        label: 'Автоделегация',
        count: counts ? counts.activeAutoDelegation : this.sessions().length || null,
      },
    ];
  });

  constructor() {
    this.destroyRef.onDestroy(() => {
      if (this.debounceTimer) clearTimeout(this.debounceTimer);
      this.exportSub?.unsubscribe();
    });

    this.loadSessions();

    effect(() => {
      const c = this.filterState.criteria();
      const fromUtc = this.filterState.fromUtc();
      const toUtc = this.filterState.toUtc();
      const tab = this.activeTab();
      const q = this.debouncedSearch();
      const p = this.page();

      if (tab === 'autodelegation') {
        this.loadSessions();
        return;
      }

      this.loading.set(true);
      this.api
        .getOrders({
          fromUtc,
          toUtc,
          loginsOrGroups: c.loginsOrGroups,
          firstName: c.firstName,
          provider: c.provider,
          balanceType: c.balanceType,
          status: tab === 'refunded' ? 'REFUNDED' : '',
          q,
          page: p,
          size: 25,
        })
        .subscribe({
          next: (resp) => {
            this.ordersResp.set(resp);
            this.loading.set(false);
          },
          error: () => this.loading.set(false),
        });
    });
  }

  onTabChange(tab: string): void {
    this.activeTab.set(tab as OrdersSubTab);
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

  cycleProvider(): void {
    const order = ['', 'NETTS', 'ITRX', 'TRXX', 'CATFEE'] as const;
    const curr = this.filterState.criteria().provider;
    const next = order[(order.indexOf(curr) + 1) % order.length];
    this.page.set(0);
    this.filterState.setProvider(next);
  }

  cycleBalanceType(): void {
    const order = ['', 'INDIVIDUAL', 'GROUP'] as const;
    const curr = this.filterState.criteria().balanceType;
    const next = order[(order.indexOf(curr) + 1) % order.length];
    this.page.set(0);
    this.filterState.setBalanceType(next);
  }

  inspect(order: OrderItem): void {
    const query = order.serial || String(order.id);
    void this.router.navigate(['/orders/inspect'], { queryParams: { q: query } });
  }

  exportExcel(): void {
    if (this.exporting()) {
      return;
    }
    const c = this.filterState.criteria();
    this.exporting.set(true);
    this.exportSub?.unsubscribe();
    this.exportSub = this.api
      .exportOrdersExcel({
        fromUtc: this.filterState.fromUtc(),
        toUtc: this.filterState.toUtc(),
        loginsOrGroups: c.loginsOrGroups,
        firstName: c.firstName,
        provider: c.provider,
        balanceType: c.balanceType,
        status: this.activeTab() === 'refunded' ? 'REFUNDED' : '',
        q: this.searchInput().trim(),
      })
      .subscribe({
        next: (response) => {
          this.exporting.set(false);
          const blob = response.body;
          if (!blob) {
            this.toast.show('Не удалось сформировать файл Excel', 'error', 3000);
            return;
          }
          const filename = this.extractFilename(response.headers.get('Content-Disposition'));
          this.triggerFileDownload(blob, filename);
          this.toast.show(`Файл ${filename} загружен`, 'success', 2500);
        },
        error: () => {
          this.exporting.set(false);
          this.toast.show('Ошибка экспорта заказов в Excel', 'error', 3000);
        },
      });
  }

  triggerFileDownload(blob: Blob, filename: string): void {
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.style.display = 'none';
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  private extractFilename(contentDisposition: string | null): string {
    if (contentDisposition) {
      const utf8Match = /filename\*=UTF-8''([^;\n]+)/i.exec(contentDisposition);
      if (utf8Match?.[1]) {
        try {
          return decodeURIComponent(utf8Match[1].trim());
        } catch {
          return utf8Match[1].trim();
        }
      }
      const match = /filename="?([^";\n]+)"?/i.exec(contentDisposition);
      if (match?.[1]) {
        return match[1].trim();
      }
    }
    return 'orders.xlsx';
  }

  formatUser(o: OrderItem): string {
    const handle = o.username ? `@${o.username}` : o.balanceLabel || '—';
    return o.firstName ? `${handle} (${o.firstName})` : handle;
  }

  statusTone(status: string): 'success' | 'error' | 'warning' | 'neutral' {
    if (status === 'COMPLETED') return 'success';
    if (status === 'REFUNDED') return 'error';
    if (status === 'PENDING') return 'warning';
    return 'neutral';
  }

  private loadSessions(): void {
    this.sessionsLoading.set(true);
    this.api.getAutoDelegationSessions().subscribe({
      next: (list) => {
        this.sessions.set(list);
        this.sessionsLoading.set(false);
      },
      error: () => this.sessionsLoading.set(false),
    });
  }
}
