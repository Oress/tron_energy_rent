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
  AmlChecksResponse,
  AutoAmlSession,
} from '../../core/models/dashboard.models';
import { LocalDatePipe } from '../../core/pipes/local-date.pipe';
import { RelativeTimePipe } from '../../core/pipes/relative-time.pipe';
import { TrxPipe } from '../../core/pipes/trx.pipe';
import { DashboardApiService } from '../../core/services/dashboard-api.service';
import { FilterStateService } from '../../core/services/filter-state.service';
import {
  NrgBadgeComponent,
  NrgCardComponent,
  NrgCopyChipComponent,
  NrgDataTableComponent,
  NrgEmptyStateComponent,
  NrgKpiTileComponent,
  NrgPaginationComponent,
  NrgSegmentedTabsComponent,
  NrgSkeletonComponent,
  NrgTabItem,
} from '../../ui';

type AmlTab = 'checks' | 'auto';

@Component({
  selector: 'nrg-aml-page',
  standalone: true,
  imports: [
    FormsModule,
    TrxPipe,
    LocalDatePipe,
    RelativeTimePipe,
    NrgCardComponent,
    NrgBadgeComponent,
    NrgCopyChipComponent,
    NrgKpiTileComponent,
    NrgSegmentedTabsComponent,
    NrgDataTableComponent,
    NrgPaginationComponent,
    NrgEmptyStateComponent,
    NrgSkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="aml-page">
      <!-- Top 2-Col Summary Strip -->
      <section class="aml-summary-grid">
        <nrg-kpi-tile
          label="AML Прибыль ({{ filterState.periodLabel() }})"
          [value]="(checksResp()?.periodProfitSun ?? 0) | trx: true"
          unit="TRX"
          [valueTone]="(checksResp()?.periodProfitSun ?? 0) >= 0 ? 'profit' : 'loss'"
        />
        <nrg-kpi-tile
          label="Всего проверок"
          [value]="(checksResp()?.totalChecks ?? 0).toLocaleString('en-US')"
          sublabel="ELLIPTIC • BITOK"
        />
      </section>

      <nrg-segmented-tabs
        [tabs]="tabs()"
        [activeId]="activeTab()"
        (activeChange)="onTabChange($event)"
      />

      <!-- TAB 1: AML CHECKS -->
      @if (activeTab() === 'checks') {
        <div class="aml-controls">
          <div class="aml-search-wrap">
            <span class="material-symbols-outlined aml-search-icon">search</span>
            <input
              type="text"
              class="nrg-input aml-search-input"
              placeholder="Поиск по кошельку, № заказа, @нику..."
              [ngModel]="searchInput()"
              (ngModelChange)="onSearchChange($event)"
            />
          </div>
          <div class="aml-prov-pills">
            @for (p of amlProviders; track p.id) {
              <button
                type="button"
                class="aml-prov-pill nrg-label-sm"
                [class.aml-prov-pill--active]="amlProvider() === p.id"
                (click)="selectProvider(p.id)"
              >
                {{ p.label }}
              </button>
            }
          </div>
        </div>

        @if (loading() && !checksResp()) {
          <nrg-skeleton [count]="4" [height]="124" />
        } @else if (checksResp(); as resp) {
          @if (resp.page.items.length === 0) {
            <nrg-empty-state icon="verified_user" title="AML-проверки не найдены" />
          } @else {
            <!-- Mobile Cards -->
            <div class="nrg-mobile-only aml-cards">
              @for (item of resp.page.items; track item.id) {
                <nrg-card surface="container" padding="md">
                  <div class="aml-card">
                    <div class="aml-row-between">
                      <div class="aml-id-line">
                        <span class="nrg-mono-sm nrg-text-muted">#{{ item.id }}</span>
                        <span class="nrg-body-sm aml-strong nrg-truncate">
                          {{ item.username ? '@' + item.username : '—' }}
                          ({{ item.balanceType === 'GROUP' ? 'Групповой' : 'Личный' }})
                        </span>
                      </div>
                      <span class="nrg-mono-sm nrg-text-secondary">
                        {{ item.createdAt | localDate: 'short' }}
                      </span>
                    </div>

                    <div class="aml-row-between">
                      <nrg-copy-chip
                        [value]="item.walletAddress"
                        [externalUrl]="item.walletAddress ? 'https://tronscan.org/#/address/' + item.walletAddress : null"
                      />
                      <div class="aml-badges">
                        @if (item.provider) {
                          <nrg-badge tone="primary">{{ item.provider }}</nrg-badge>
                        }
                        @if (item.tariffLabel) {
                          <nrg-badge>{{ item.tariffLabel }}</nrg-badge>
                        }
                      </div>
                    </div>

                    <div class="aml-fin-grid">
                      <div>
                        <span class="nrg-label-sm nrg-text-secondary">Сумма</span>
                        <div class="nrg-mono-md">{{ item.paidSun | trx }} TRX</div>
                      </div>
                      <div>
                        <span class="nrg-label-sm nrg-text-secondary">Комиссия</span>
                        <div class="nrg-mono-md">{{ item.feeSun | trx }} TRX</div>
                      </div>
                      <div class="aml-right">
                        <span class="nrg-label-sm nrg-text-secondary">Прибыль</span>
                        <div
                          class="nrg-mono-md"
                          [class.nrg-text-profit]="item.profitSun >= 0"
                          [class.nrg-text-loss]="item.profitSun < 0"
                        >
                          {{ item.profitSun | trx: true }} TRX
                        </div>
                      </div>
                    </div>

                    <div class="aml-row-between aml-card__foot">
                      <span class="nrg-mono-sm nrg-text-muted nrg-truncate">
                        {{ item.clientOrderId ? '#' + item.clientOrderId : '—' }}
                      </span>
                      <div class="aml-badges">
                        <nrg-badge [tone]="amlStatusTone(item.status)">
                          {{ item.status || '—' }}
                        </nrg-badge>
                        @if (item.paymentStatus) {
                          <nrg-badge>Внутр.: {{ item.paymentStatus }}</nrg-badge>
                        }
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
                      <th>ID</th>
                      <th>Дата</th>
                      <th>Пользователь</th>
                      <th>Провайдер</th>
                      <th>Тариф</th>
                      <th>Кошелёк</th>
                      <th class="num">Сумма</th>
                      <th class="num">Комиссия</th>
                      <th class="num">Прибыль</th>
                      <th>Статус</th>
                      <th>Внутр.</th>
                      <th>№ Заказа</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (item of resp.page.items; track item.id) {
                      <tr>
                        <td class="nrg-mono-sm nrg-text-muted">#{{ item.id }}</td>
                        <td class="nrg-mono-sm nrg-text-muted">{{ item.createdAt | localDate: 'short' }}</td>
                        <td>
                          {{ item.username ? '@' + item.username : '—' }}
                          @if (item.firstName) {
                            <span class="nrg-text-secondary">({{ item.firstName }})</span>
                          }
                        </td>
                        <td>
                          <nrg-badge tone="primary">{{ item.provider || '—' }}</nrg-badge>
                        </td>
                        <td class="nrg-text-secondary">{{ item.tariffLabel || '—' }}</td>
                        <td>
                          <nrg-copy-chip
                            [value]="item.walletAddress"
                            [externalUrl]="item.walletAddress ? 'https://tronscan.org/#/address/' + item.walletAddress : null"
                          />
                        </td>
                        <td class="num">{{ item.paidSun | trx }}</td>
                        <td class="num nrg-text-secondary">{{ item.feeSun | trx }}</td>
                        <td
                          class="num aml-strong"
                          [class.nrg-text-profit]="item.profitSun >= 0"
                          [class.nrg-text-loss]="item.profitSun < 0"
                        >
                          {{ item.profitSun | trx: true }}
                        </td>
                        <td>
                          <nrg-badge [tone]="amlStatusTone(item.status)">{{ item.status || '—' }}</nrg-badge>
                        </td>
                        <td>
                          <nrg-badge>{{ item.paymentStatus || '—' }}</nrg-badge>
                        </td>
                        <td class="nrg-mono-sm nrg-text-muted">{{ item.clientOrderId || '—' }}</td>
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
      }

      <!-- AUTO-AML WATCHLIST SECTION (shown on Auto tab AND previewed below Checks) -->
      <section class="aml-auto-sec">
        <div class="aml-row-between">
          <h2 class="nrg-headline-sm aml-sec-title">Мониторинг Авто-АМЛ</h2>
          <nrg-badge [tone]="autoSessions().length > 0 ? 'success' : 'neutral'">
            {{ autoSessions().length }} активных
          </nrg-badge>
        </div>

        @if (autoSessions().length === 0) {
          <nrg-empty-state
            icon="shield"
            title="0 активных сессий Авто-АМЛ"
            description="Активный мониторинг входящих переводов для пользователей сейчас не запущен."
          />
        } @else {
          <div class="aml-auto-grid">
            @for (s of autoSessions(); track s.sessionId) {
              <nrg-card surface="container" padding="md">
                <div class="aml-card">
                  <div class="aml-row-between">
                    <div class="aml-id-line">
                      <span class="nrg-mono-sm nrg-text-muted">Session #{{ s.sessionId }}</span>
                      <nrg-copy-chip
                        [value]="s.watchedAddress"
                        [externalUrl]="'https://tronscan.org/#/address/' + s.watchedAddress"
                      />
                    </div>
                    @if (s.amlProvider) {
                      <nrg-badge tone="primary">{{ s.amlProvider }}</nrg-badge>
                    }
                  </div>

                  <div class="aml-row-between">
                    <span class="nrg-body-sm aml-strong nrg-truncate">
                      {{ s.username ? '@' + s.username : (s.firstName || 'TG: ' + s.userTelegramId) }}
                      <span class="nrg-text-muted nrg-mono-sm"> • TG: {{ s.userTelegramId }}</span>
                    </span>
                    <span class="nrg-mono-md aml-strong">
                      {{ (s.balanceTrx ?? 0).toFixed(3) }} <span class="nrg-label-sm nrg-text-secondary">TRX</span>
                    </span>
                  </div>

                  <div class="aml-auto-meta">
                    <div>
                      <span class="nrg-label-sm nrg-text-secondary">Порог</span>
                      <div class="nrg-mono-sm">&ge; {{ (s.thresholdUsdt ?? 0).toLocaleString('en-US') }} USDT</div>
                    </div>
                    <div>
                      <span class="nrg-label-sm nrg-text-secondary">За 24ч</span>
                      <div class="nrg-mono-sm">{{ s.amlChecksLast24h }} пров.</div>
                    </div>
                    <div>
                      <span class="nrg-label-sm nrg-text-secondary">Посл. проверка</span>
                      <div class="nrg-body-sm">{{ s.lastAmlCheckAt | relativeTime: 'ago' }}</div>
                    </div>
                    <div>
                      <span class="nrg-label-sm nrg-text-secondary">Возраст</span>
                      <div class="nrg-mono-sm">{{ s.sessionCreatedAt | relativeTime: 'age' }}</div>
                    </div>
                  </div>
                </div>
              </nrg-card>
            }
          </div>
        }
      </section>
    </div>
  `,
  styles: `
    .aml-page {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }

    .aml-summary-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
    }

    .aml-controls {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    @media (min-width: 768px) {
      .aml-controls {
        flex-direction: row;
        align-items: center;
      }
    }

    .aml-search-wrap {
      position: relative;
      flex: 1;
    }

    .aml-search-icon {
      position: absolute;
      left: 10px;
      top: 50%;
      transform: translateY(-50%);
      font-size: 18px;
      color: var(--nrg-outline);
      pointer-events: none;
    }

    .aml-search-input {
      padding-left: 34px;
    }

    .aml-prov-pills {
      display: flex;
      gap: 6px;
    }

    .aml-prov-pill {
      height: 36px;
      padding: 0 12px;
      border-radius: var(--nrg-radius-md);
      border: 1px solid var(--nrg-border);
      background: var(--nrg-surface-container);
      color: var(--nrg-on-surface-variant);
      transition: all var(--nrg-motion-fast);
    }

    .aml-prov-pill--active {
      border-color: var(--nrg-primary-container);
      background: var(--nrg-primary-soft);
      color: var(--nrg-primary);
      font-weight: 600;
    }

    .aml-cards {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .aml-card {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .aml-row-between {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      min-width: 0;
    }

    .aml-id-line {
      display: flex;
      align-items: center;
      gap: 8px;
      min-width: 0;
    }

    .aml-strong {
      font-weight: 600;
    }

    .aml-badges {
      display: flex;
      align-items: center;
      gap: 6px;
      flex-shrink: 0;
    }

    .aml-fin-grid {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 8px;
      padding-top: 8px;
      border-top: 1px solid var(--nrg-border-subtle);
    }

    .aml-right {
      text-align: right;
    }

    .aml-card__foot {
      padding-top: 8px;
      border-top: 1px solid var(--nrg-border-subtle);
    }

    .aml-auto-sec {
      display: flex;
      flex-direction: column;
      gap: 10px;
      padding-top: 4px;
    }

    .aml-sec-title {
      margin: 0;
    }

    .aml-auto-grid {
      display: grid;
      grid-template-columns: 1fr;
      gap: 10px;
    }

    @media (min-width: 768px) {
      .aml-auto-grid {
        grid-template-columns: 1fr 1fr;
      }
    }

    .aml-auto-meta {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 8px 12px;
      padding-top: 8px;
      border-top: 1px solid var(--nrg-border-subtle);
    }
  `,
})
export class AmlPageComponent {
  private readonly api = inject(DashboardApiService);
  readonly filterState = inject(FilterStateService);

  readonly activeTab = signal<AmlTab>('checks');
  readonly searchInput = signal('');
  readonly debouncedSearch = signal('');
  readonly amlProvider = signal('');
  readonly page = linkedSignal(() => {
    this.filterState.criteria();
    this.debouncedSearch();
    this.amlProvider();
    return 0;
  });
  readonly loading = signal(true);

  readonly checksResp = signal<AmlChecksResponse | null>(null);
  readonly autoSessions = signal<AutoAmlSession[]>([]);

  readonly amlProviders = [
    { id: '', label: 'Все' },
    { id: 'ELLIPTIC', label: 'ELLIPTIC' },
    { id: 'BITOK', label: 'BITOK' },
  ];

  private debounceTimer: ReturnType<typeof setTimeout> | null = null;

  readonly tabs = computed<NrgTabItem[]>(() => {
    const r = this.checksResp();
    return [
      { id: 'checks', label: 'Проверки', count: r ? r.totalChecks : null },
      { id: 'auto', label: 'Авто-АМЛ сессии', count: this.autoSessions().length },
    ];
  });

  constructor() {
    this.loadAutoSessions();

    effect(() => {
      const c = this.filterState.criteria();
      const fromUtc = this.filterState.fromUtc();
      const toUtc = this.filterState.toUtc();
      const q = this.debouncedSearch();
      const pv = this.amlProvider();
      const p = this.page();

      this.loading.set(true);
      this.api
        .getAmlChecks({
          fromUtc,
          toUtc,
          loginsOrGroups: c.loginsOrGroups,
          firstName: c.firstName,
          provider: pv,
          balanceType: c.balanceType,
          q,
          page: p,
          size: 25,
        })
        .subscribe({
          next: (res) => {
            this.checksResp.set(res);
            this.loading.set(false);
          },
          error: () => this.loading.set(false),
        });
    });
  }

  onTabChange(tab: string): void {
    this.activeTab.set(tab as AmlTab);
    if (tab === 'auto') {
      this.loadAutoSessions();
    }
  }

  onSearchChange(val: string): void {
    this.searchInput.set(val);
    if (this.debounceTimer) clearTimeout(this.debounceTimer);
    this.debounceTimer = setTimeout(() => {
      this.page.set(0);
      this.debouncedSearch.set(val.trim());
    }, 300);
  }

  selectProvider(id: string): void {
    this.amlProvider.set(id);
    this.page.set(0);
  }

  amlStatusTone(status: string | null): 'success' | 'error' | 'warning' | 'neutral' {
    if (status === 'COMPLETED') return 'success';
    if (status === 'FAILED' || status === 'ERROR') return 'error';
    if (status === 'PENDING' || status === 'IN_PROGRESS') return 'warning';
    return 'neutral';
  }

  private loadAutoSessions(): void {
    this.api.getAutoAmlSessions().subscribe({
      next: (list) => this.autoSessions.set(list),
    });
  }
}
