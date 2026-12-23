import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { OrderItem } from '../../core/models/dashboard.models';
import { LocalDatePipe } from '../../core/pipes/local-date.pipe';
import { TrxPipe } from '../../core/pipes/trx.pipe';
import { ClipboardService } from '../../core/services/clipboard.service';
import { DashboardApiService } from '../../core/services/dashboard-api.service';
import { FilterStateService } from '../../core/services/filter-state.service';
import { ToastService } from '../../core/services/toast.service';
import {
  NrgBadgeComponent,
  NrgButtonComponent,
  NrgCardComponent,
  NrgCopyChipComponent,
  NrgEmptyStateComponent,
  NrgSkeletonComponent,
} from '../../ui';

@Component({
  selector: 'nrg-order-inspector-page',
  standalone: true,
  imports: [
    FormsModule,
    TrxPipe,
    LocalDatePipe,
    NrgCardComponent,
    NrgBadgeComponent,
    NrgButtonComponent,
    NrgCopyChipComponent,
    NrgEmptyStateComponent,
    NrgSkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="insp-page">
      <!-- Header + Lookup Bar -->
      <div class="insp-head">
        <div class="insp-head__row">
          <nrg-button variant="icon" ariaLabel="Назад" (clicked)="goBack()">
            <span class="material-symbols-outlined">chevron_left</span>
          </nrg-button>
          <h1 class="nrg-headline-sm insp-head__title">Инспектор заказа</h1>
        </div>

        <form class="insp-lookup" (ngSubmit)="runLookup()">
          <span class="material-symbols-outlined insp-lookup__icon">search</span>
          <input
            type="text"
            name="q"
            class="insp-lookup__input nrg-input-mono"
            placeholder="№ заказа itrx.io, correlation_id, TxID или ID..."
            [ngModel]="query()"
            (ngModelChange)="query.set($event)"
          />
          @if (query()) {
            <button
              type="button"
              class="insp-lookup__action"
              title="Очистить"
              (click)="clear()"
            >
              <span class="material-symbols-outlined">close</span>
            </button>
          }
          <button
            type="button"
            class="insp-lookup__action insp-lookup__action--paste"
            title="Вставить из буфера"
            (click)="paste()"
          >
            <span class="material-symbols-outlined">content_paste</span>
          </button>
          <nrg-button type="submit" variant="primary" size="sm">Найти</nrg-button>
        </form>
      </div>

      @if (loading()) {
        <nrg-skeleton [count]="3" [height]="140" />
      } @else if (searched() && results().length === 0) {
        <nrg-empty-state
          icon="search_off"
          title="Заказ не найден"
          description="Проверьте № заказа itrx.io, correlation_id, хэш транзакции или ID заказа."
        />
      } @else if (selected(); as o) {
        @if (results().length > 1) {
          <div class="insp-multi nrg-no-scrollbar">
            @for (item of results(); track item.id) {
              <button
                type="button"
                class="insp-multi__pill nrg-mono-sm"
                [class.insp-multi__pill--active]="item.id === o.id"
                (click)="selected.set(item)"
              >
                #{{ item.id }} • {{ item.orderStatus }}
              </button>
            }
          </div>
        }

        <!-- Hero Summary Card -->
        <nrg-card surface="low" padding="lg">
          <div class="insp-hero__head">
            <div class="insp-hero__title-row">
              <span class="nrg-title-md">Заказ #{{ o.id }}</span>
              <span class="nrg-text-muted">•</span>
              <span class="nrg-mono-sm nrg-text-secondary">{{ o.createdAt | localDate: 'full' }}</span>
            </div>
            <nrg-badge
              [tone]="o.orderStatus === 'COMPLETED' ? 'success' : o.orderStatus === 'REFUNDED' ? 'error' : 'warning'"
            >
              {{ o.orderStatus }}
            </nrg-badge>
          </div>

          <div class="insp-hero__kpis">
            <div class="insp-kpi-box">
              <span class="nrg-label-sm nrg-text-secondary">Энергия</span>
              <span class="nrg-mono-md">
                {{ (o.energyAmount ?? 0).toLocaleString('en-US') }}
              </span>
              <span class="nrg-label-sm nrg-text-muted">{{ o.txAmount ?? 1 }} транз.</span>
            </div>
            <div class="insp-kpi-box">
              <span class="nrg-label-sm nrg-text-secondary">Доход</span>
              <span class="nrg-mono-md">{{ o.sunAmount | trx }} <span class="nrg-label-sm nrg-text-secondary">TRX</span></span>
            </div>
            <div class="insp-kpi-box">
              <span class="nrg-label-sm nrg-text-secondary">Чистая прибыль</span>
              <span
                class="nrg-mono-md"
                [class.nrg-text-profit]="o.profitSun >= 0"
                [class.nrg-text-loss]="o.profitSun < 0"
              >
                {{ o.profitSun | trx: true }} <span class="nrg-label-sm">TRX</span>
              </span>
            </div>
          </div>
        </nrg-card>

        <div class="insp-grid">
          <!-- Client & Parameters -->
          <nrg-card surface="low" padding="lg">
            <h2 class="nrg-title-md insp-card-title">Клиент и параметры</h2>
            <div class="insp-kv-list">
              <div class="insp-kv">
                <span class="nrg-body-sm nrg-text-secondary">Клиент</span>
                <span class="nrg-body-sm insp-kv__val">
                  {{ o.username ? '@' + o.username : '—' }}
                  @if (o.firstName) {
                    ({{ o.firstName }})
                  }
                </span>
              </div>
              <div class="insp-kv">
                <span class="nrg-body-sm nrg-text-secondary">Тип баланса</span>
                <nrg-badge [tone]="o.balanceType === 'GROUP' ? 'primary' : 'neutral'">
                  {{ o.balanceType === 'GROUP' ? (o.balanceLabel ? 'Групповой • ' + o.balanceLabel : 'Групповой') : 'Личный' }}
                </nrg-badge>
              </div>
              <div class="insp-kv">
                <span class="nrg-body-sm nrg-text-secondary">Провайдер</span>
                <nrg-badge [mono]="true">{{ o.energyProvider || '—' }}</nrg-badge>
              </div>
              <div class="insp-kv">
                <span class="nrg-body-sm nrg-text-secondary">Тариф</span>
                <span class="nrg-mono-sm">{{ o.tariffLabel || '—' }}</span>
              </div>
              <div class="insp-kv">
                <span class="nrg-body-sm nrg-text-secondary">Активация кош.</span>
                <span class="nrg-mono-sm">{{ o.activationFeeSun | trx }} TRX</span>
              </div>
              <div class="insp-kv">
                <span class="nrg-body-sm nrg-text-secondary">Автоделегация</span>
                <span class="nrg-body-sm nrg-text-muted">
                  {{ o.autodelegateSessionId ? 'Сессия #' + o.autodelegateSessionId : '— (разовый заказ)' }}
                </span>
              </div>
            </div>
          </nrg-card>

          <!-- Financial Breakdown -->
          <nrg-card surface="low" padding="lg">
            <h2 class="nrg-title-md insp-card-title">Финансовый расчёт</h2>
            <div class="insp-kv-list">
              <div class="insp-kv">
                <span class="nrg-body-sm nrg-text-secondary">Списано с клиента (Доход)</span>
                <span class="nrg-mono-sm">{{ o.sunAmount | trx }} TRX</span>
              </div>
              <div class="insp-kv">
                <span class="nrg-body-sm nrg-text-secondary">Комиссия провайдера</span>
                <span class="nrg-mono-sm nrg-text-loss">-{{ o.providerFeeSun | trx }} TRX</span>
              </div>
              <div class="insp-kv">
                <span class="nrg-body-sm nrg-text-secondary">Реферальные отчисления</span>
                <span class="nrg-mono-sm nrg-text-secondary">{{ o.refCommissionSun | trx }} TRX</span>
              </div>
              <div class="insp-kv">
                <span class="nrg-body-sm nrg-text-secondary">Остаток от реф. программы</span>
                <span class="nrg-mono-sm nrg-text-secondary">{{ o.refProfitRemainderSun | trx }} TRX</span>
              </div>
              <div class="insp-kv insp-kv--total">
                <span class="nrg-body-md insp-kv__total-label">Итоговая прибыль</span>
                <span
                  class="nrg-mono-md insp-kv__total-val"
                  [class.nrg-text-profit]="o.profitSun >= 0"
                  [class.nrg-text-loss]="o.profitSun < 0"
                >
                  {{ o.profitSun | trx: true }} TRX
                </span>
              </div>
            </div>
          </nrg-card>
        </div>

        <!-- Blockchain & Traceability -->
        <nrg-card surface="low" padding="lg">
          <h2 class="nrg-title-md insp-card-title">Блокчейн и идентификаторы</h2>
          <div class="insp-kv-list">
            <div class="insp-kv">
              <span class="nrg-body-sm nrg-text-secondary">Получатель энергии</span>
              <nrg-copy-chip
                [value]="o.receiveAddress"
                [head]="6"
                [tail]="6"
                [externalUrl]="o.receiveAddress ? 'https://tronscan.org/#/address/' + o.receiveAddress : null"
              />
            </div>
            <div class="insp-kv">
              <span class="nrg-body-sm nrg-text-secondary">Кошелёк пополнения</span>
              <nrg-copy-chip
                [value]="o.depositAddress"
                [head]="6"
                [tail]="6"
                [externalUrl]="o.depositAddress ? 'https://tronscan.org/#/address/' + o.depositAddress : null"
              />
            </div>
            <div class="insp-kv">
              <span class="nrg-body-sm nrg-text-secondary">№ Заказа ITRX.io</span>
              <nrg-copy-chip [value]="o.serial" [head]="8" [tail]="8" />
            </div>
            <div class="insp-kv">
              <span class="nrg-body-sm nrg-text-secondary">Транзакция (TxID)</span>
              <nrg-copy-chip
                [value]="o.txId"
                [head]="8"
                [tail]="8"
                [externalUrl]="o.txId ? 'https://tronscan.org/#/transaction/' + o.txId : null"
              />
            </div>
            <div class="insp-kv">
              <span class="nrg-mono-sm nrg-text-secondary">correlation_id</span>
              <nrg-copy-chip [value]="o.correlationId" [head]="8" [tail]="6" />
            </div>
            <div class="insp-kv">
              <span class="nrg-mono-sm nrg-text-secondary">message_to_update</span>
              <span class="nrg-mono-sm">{{ o.messageToUpdate ?? '—' }}</span>
            </div>
          </div>
        </nrg-card>

        <!-- Action Buttons -->
        <div class="insp-actions">
          <nrg-button variant="secondary" [block]="true" (clicked)="viewAllUserOrders(o)">
            Все заказы {{ o.username ? '@' + o.username : (o.balanceLabel || 'юзера') }}
          </nrg-button>
          @if (o.txId) {
            <a
              class="insp-tronscan-btn nrg-label-md"
              [href]="'https://tronscan.org/#/transaction/' + o.txId"
              target="_blank"
              rel="noopener noreferrer"
            >
              Открыть в Tronscan ↗
            </a>
          }
        </div>
      } @else {
        <nrg-empty-state
          icon="manage_search"
          title="Введите идентификатор заказа"
          description="Поддерживается поиск по № заказа itrx.io (serial), correlation_id, хэшу транзакции (TxID) или числовому ID заказа."
        />
      }
    </div>
  `,
  styles: `
    .insp-page {
      display: flex;
      flex-direction: column;
      gap: 12px;
      max-width: 860px;
      margin: 0 auto;
    }

    .insp-head {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .insp-head__row {
      display: flex;
      align-items: center;
      gap: 10px;
    }

    .insp-head__title {
      margin: 0;
    }

    .insp-lookup {
      display: flex;
      align-items: center;
      gap: 6px;
      padding: 4px 6px 4px 10px;
      border-radius: var(--nrg-radius-lg);
      background: var(--nrg-surface-lowest);
      border: 1px solid var(--nrg-border);
      transition: border-color var(--nrg-motion-fast);
    }

    .insp-lookup:focus-within {
      border-color: var(--nrg-primary-container);
    }

    .insp-lookup__icon {
      font-size: 18px;
      color: var(--nrg-outline);
      flex-shrink: 0;
    }

    .insp-lookup__input {
      flex: 1;
      min-width: 0;
      min-height: 32px;
      border: none;
      background: transparent;
      outline: none;
      font-size: var(--nrg-input-font-size);
      color: var(--nrg-on-surface);
    }

    .insp-lookup__action {
      width: 28px;
      height: 28px;
      border: none;
      border-radius: var(--nrg-radius-sm);
      background: transparent;
      color: var(--nrg-outline);
      display: inline-flex;
      align-items: center;
      justify-content: center;
      flex-shrink: 0;
    }

    .insp-lookup__action:hover {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
    }

    .insp-lookup__action--paste {
      color: var(--nrg-primary);
    }

    .insp-multi {
      display: flex;
      gap: 6px;
      overflow-x: auto;
    }

    .insp-multi__pill {
      padding: 6px 10px;
      border-radius: var(--nrg-radius-md);
      border: 1px solid var(--nrg-border);
      background: var(--nrg-surface-container);
      color: var(--nrg-on-surface-variant);
      white-space: nowrap;
    }

    .insp-multi__pill--active {
      border-color: var(--nrg-primary-container);
      background: var(--nrg-primary-soft);
      color: var(--nrg-primary);
    }

    .insp-hero__head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      margin-bottom: 12px;
      flex-wrap: wrap;
    }

    .insp-hero__title-row {
      display: flex;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
    }

    .insp-hero__kpis {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 8px;
      padding-top: 12px;
      border-top: 1px solid var(--nrg-border-subtle);
    }

    .insp-kpi-box {
      display: flex;
      flex-direction: column;
      gap: 4px;
      padding: 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-lowest);
      border: 1px solid var(--nrg-border-subtle);
      min-width: 0;
    }

    .insp-grid {
      display: grid;
      grid-template-columns: 1fr;
      gap: 12px;
    }

    @media (min-width: 768px) {
      .insp-grid {
        grid-template-columns: 1fr 1fr;
      }
    }

    .insp-card-title {
      margin: 0 0 8px;
    }

    .insp-kv-list {
      display: flex;
      flex-direction: column;
    }

    .insp-kv {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      padding: 9px 0;
      border-bottom: 1px solid var(--nrg-border-subtle);
      min-width: 0;
    }

    .insp-kv:last-child {
      border-bottom: none;
      padding-bottom: 0;
    }

    .insp-kv__val {
      font-weight: 500;
      text-align: right;
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
    }

    .insp-kv--total {
      padding-top: 12px;
      margin-top: 4px;
      border-top: 1px solid var(--nrg-border);
    }

    .insp-kv__total-label {
      font-weight: 600;
    }

    .insp-kv__total-val {
      font-weight: 700;
    }

    .insp-actions {
      display: grid;
      grid-template-columns: 1fr;
      gap: 10px;
    }

    @media (min-width: 480px) {
      .insp-actions {
        grid-template-columns: 1fr 1fr;
      }
    }

    .insp-tronscan-btn {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      height: 36px;
      padding: 0 14px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-primary-container);
      color: var(--nrg-on-primary-fixed);
      font-weight: 600;
      transition: opacity var(--nrg-motion-fast);
    }

    .insp-tronscan-btn:hover {
      opacity: 0.92;
    }
  `,
})
export class OrderInspectorPageComponent {
  private readonly api = inject(DashboardApiService);
  private readonly clipboard = inject(ClipboardService);
  private readonly toast = inject(ToastService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly filterState = inject(FilterStateService);

  readonly query = signal('');
  readonly loading = signal(false);
  readonly searched = signal(false);
  readonly results = signal<OrderItem[]>([]);
  readonly selected = signal<OrderItem | null>(null);

  constructor() {
    this.route.queryParamMap.subscribe((params) => {
      const q = params.get('q') || this.route.snapshot.paramMap.get('query') || '';
      if (q) {
        this.query.set(q);
        this.fetch(q);
      }
    });
  }

  runLookup(): void {
    const q = this.query().trim();
    if (!q) return;
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { q },
      replaceUrl: true,
    });
    this.fetch(q);
  }

  clear(): void {
    this.query.set('');
    this.results.set([]);
    this.selected.set(null);
    this.searched.set(false);
  }

  async paste(): Promise<void> {
    const text = await this.clipboard.readText();
    if (text === null) {
      this.toast.show('Вставьте вручную (Ctrl+V / ⌘V)', 'default');
      return;
    }
    const trimmed = text.trim();
    if (!trimmed) {
      this.toast.show('Буфер обмена пуст', 'default');
      return;
    }
    this.query.set(trimmed);
    this.runLookup();
  }

  goBack(): void {
    void this.router.navigate(['/orders']);
  }

  viewAllUserOrders(order: OrderItem): void {
    const target = order.balanceType === 'GROUP' ? order.balanceLabel || '' : order.username || '';
    if (target) {
      this.filterState.filterByUser(target);
    }
    void this.router.navigate(['/orders']);
  }

  private fetch(q: string): void {
    this.loading.set(true);
    this.searched.set(true);
    this.api.inspectOrder(q).subscribe({
      next: (list) => {
        this.results.set(list);
        this.selected.set(list[0] ?? null);
        this.loading.set(false);
      },
      error: () => {
        this.results.set([]);
        this.selected.set(null);
        this.loading.set(false);
      },
    });
  }
}
