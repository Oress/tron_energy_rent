import { HttpErrorResponse } from '@angular/common/http';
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
import { Subscription } from 'rxjs';
import {
  CashflowCounts,
  DepositItem,
  DepositRetryOptionsResponse,
  ManualAdjustmentItem,
  PageResponse,
  WithdrawalItem,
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
import { DepositRetryDialogComponent } from './deposit-retry-dialog.component';

type CashflowTab = 'deposits' | 'withdrawals' | 'manual';

@Component({
  selector: 'nrg-cashflow-page',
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
    DepositRetryDialogComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="cf-page">
      <nrg-segmented-tabs
        [tabs]="tabs()"
        [activeId]="activeTab()"
        (activeChange)="onTabChange($event)"
      />

      @if (activeTab() !== 'manual') {
        <div class="cf-search-row">
          <div class="cf-search-wrap">
            <span class="material-symbols-outlined cf-search-icon">search</span>
            <input
              type="text"
              class="nrg-input cf-search-input"
              placeholder="Поиск по TxID, кошельку, ордеру, @нику..."
              [ngModel]="searchInput()"
              (ngModelChange)="onSearchChange($event)"
            />
          </div>
          @if (activeTab() === 'deposits') {
            <div class="cf-ex-controls">
              <div class="cf-ex-pills">
                @for (p of exchangeProviders; track p.id) {
                  <button
                    type="button"
                    class="cf-ex-pill nrg-label-sm"
                    [class.cf-ex-pill--active]="exchangeProvider() === p.id"
                    (click)="selectExchangeProvider(p.id)"
                  >
                    {{ p.label }}
                  </button>
                }
              </div>
              <nrg-button
                variant="icon"
                ariaLabel="Обновить список депозитов"
                title="Обновить"
                [loading]="loading()"
                (clicked)="refreshList()"
              >
                @if (!loading()) {
                  <span class="material-symbols-outlined" aria-hidden="true">refresh</span>
                }
              </nrg-button>
            </div>
          }
        </div>
      }

      <!-- TAB 1: DEPOSITS -->
      @if (activeTab() === 'deposits') {
        @if (loading() && !depositsPage()) {
          <nrg-skeleton [count]="4" [height]="128" />
        } @else if (depositsPage(); as dp) {
          @if (dp.items.length === 0) {
            <nrg-empty-state
              icon="account_balance_wallet"
              title="Депозиты не найдены"
              description="За выбранный период и фильтры депозитов нет."
            />
          } @else {
            <div class="cf-cards">
              @for (d of dp.items; track d.id) {
                <nrg-card surface="container" padding="md">
                  <div class="cf-dep">
                    <div class="cf-dep__head" (click)="toggleExpand(d.id)">
                      <div class="cf-dep__id-col">
                        <div class="cf-dep__id-row">
                          <span class="nrg-mono-sm nrg-text-primary cf-strong">
                            #{{ d.id.toLocaleString('en-US') }}
                          </span>
                          <span class="nrg-text-muted">•</span>
                          <span class="nrg-body-sm cf-strong nrg-truncate">
                            {{ formatDepositOwner(d) }}
                          </span>
                        </div>
                        <span class="nrg-label-sm nrg-text-secondary nrg-tabular">
                          {{ d.createdAt | localDate: 'short' }}
                        </span>
                      </div>

                      <div class="cf-dep__right">
                        @if (d.exchangeProvider) {
                          <nrg-badge [mono]="true">{{ d.exchangeProvider }}</nrg-badge>
                        } @else {
                          <nrg-badge>TRX</nrg-badge>
                        }
                        <span class="material-symbols-outlined cf-chevron">
                          {{ isExpanded(d.id) ? 'expand_less' : 'expand_more' }}
                        </span>
                      </div>
                    </div>

                    <!-- Conversion / Amount Banner -->
                    <div class="cf-banner" (click)="toggleExpand(d.id)">
                      <div class="cf-banner__amounts">
                        @if (d.originalAmountSun) {
                          <span class="nrg-mono-md cf-strong">
                            {{ d.originalAmountSun | trx }}
                            <span class="nrg-label-sm nrg-text-secondary">USDT</span>
                          </span>
                          <span class="material-symbols-outlined cf-arrow">arrow_forward</span>
                        } @else {
                          <span class="nrg-label-sm nrg-text-secondary">Прямой депозит:</span>
                        }
                        <span class="nrg-mono-md cf-strong nrg-text-profit">
                          +{{ d.amountSun | trx }}
                          <span class="nrg-label-sm">TRX</span>
                        </span>
                      </div>
                      <nrg-badge [tone]="depositStatusTone(d.status)">
                        {{ d.status || 'COMPLETED' }}
                      </nrg-badge>
                    </div>

                    @if (d.retryable) {
                      <div class="cf-action-row">
                        <span class="nrg-label-sm nrg-text-secondary">
                          Доступен перезапуск обмена с выбором провайдера
                        </span>
                        <nrg-button
                          variant="primary"
                          size="sm"
                          (clicked)="openRetryDialog(d, $event)"
                        >
                          <span class="material-symbols-outlined cf-btn-icon" aria-hidden="true">
                            replay
                          </span>
                          Перезапустить
                        </nrg-button>
                      </div>
                    } @else if (d.retryBlockedReason) {
                      <div class="cf-retry-notice" role="status">
                        <span
                          class="material-symbols-outlined cf-retry-notice__icon"
                          aria-hidden="true"
                        >
                          info
                        </span>
                        <span class="nrg-label-sm">{{ d.retryBlockedReason }}</span>
                      </div>
                    }

                    <!-- Expandable Swap & 3-Step Traceability Pipeline -->
                    @if (isExpanded(d.id)) {
                      @if (d.originalAmountSun || d.exchangeProvider || d.exchangeOrderId) {
                        <div class="cf-swap-grid">
                          <div class="cf-mini">
                            <span class="nrg-label-sm nrg-text-secondary">Курс USDT/TRX</span>
                            <span class="nrg-mono-md">{{ d.usdtToTrxRate ?? '—' }}</span>
                          </div>
                          <div class="cf-mini">
                            <span class="nrg-label-sm nrg-text-secondary">USDT на обмен</span>
                            <span class="nrg-mono-md">
                              {{ d.exchangeSendAmountSun !== null ? (d.exchangeSendAmountSun | trx) + ' USDT' : '—' }}
                            </span>
                          </div>
                          <div class="cf-mini">
                            <span class="nrg-label-sm nrg-text-secondary">Активация акк.</span>
                            <span class="nrg-mono-md">{{ d.activationFeeSun | trx }} TRX</span>
                          </div>
                          <div class="cf-mini">
                            <span class="nrg-label-sm nrg-text-secondary">ID ордера обмена</span>
                            <span class="nrg-mono-sm nrg-text-primary nrg-truncate">
                              {{ d.exchangeOrderId || '—' }}
                            </span>
                          </div>
                        </div>
                      }

                      <div class="cf-trace">
                        <span class="nrg-label-sm nrg-text-secondary">
                          Трассировка кошельков и транзакций
                        </span>

                        <div class="cf-trace__step">
                          <div class="cf-trace__left">
                            <span class="cf-step-num nrg-mono-sm">1</span>
                            <span class="nrg-label-sm nrg-text-secondary">Депозит:</span>
                            <nrg-copy-chip [value]="d.walletFrom" />
                            <span class="material-symbols-outlined cf-arrow-sm">arrow_forward</span>
                            <nrg-copy-chip [value]="d.walletTo" />
                          </div>
                          <nrg-copy-chip
                            [value]="d.txId"
                            linkText="Tx ↗"
                            [externalUrl]="d.txId ? 'https://tronscan.org/#/transaction/' + d.txId : null"
                          />
                        </div>

                        @if (d.exchangeDepositAddress || d.exchangeUsdtTx) {
                          <div class="cf-trace__step">
                            <div class="cf-trace__left">
                              <span class="cf-step-num nrg-mono-sm">2</span>
                              <span class="nrg-label-sm nrg-text-secondary">Обменник:</span>
                              <nrg-copy-chip [value]="d.exchangeDepositAddress" />
                            </div>
                            @if (d.exchangeUsdtTx) {
                              <nrg-copy-chip
                                [value]="d.exchangeUsdtTx"
                                linkText="Tx USDT ↗"
                                [externalUrl]="'https://tronscan.org/#/transaction/' + d.exchangeUsdtTx"
                              />
                            }
                          </div>
                        }

                        @if (d.exchangePayoutAddress || d.exchangeTrxTx) {
                          <div class="cf-trace__step">
                            <div class="cf-trace__left">
                              <span class="cf-step-num nrg-mono-sm">3</span>
                              <span class="nrg-label-sm nrg-text-secondary">Получение TRX:</span>
                              <nrg-copy-chip [value]="d.exchangePayoutAddress" />
                            </div>
                            @if (d.exchangeTrxTx) {
                              <nrg-copy-chip
                                [value]="d.exchangeTrxTx"
                                linkText="Tx TRX ↗"
                                [externalUrl]="'https://tronscan.org/#/transaction/' + d.exchangeTrxTx"
                              />
                            }
                          </div>
                        }
                      </div>
                    }
                  </div>
                </nrg-card>
              }
            </div>

            <nrg-pagination
              [page]="dp.page"
              [totalPages]="dp.totalPages"
              [totalElements]="dp.totalElements"
              (pageChange)="page.set($event)"
            />
          }
        }
      }

      <!-- TAB 2: WITHDRAWALS -->
      @if (activeTab() === 'withdrawals') {
        @if (loading() && !withdrawalsPage()) {
          <nrg-skeleton [count]="4" [height]="88" />
        } @else if (withdrawalsPage(); as wp) {
          @if (wp.items.length === 0) {
            <nrg-empty-state icon="outbound" title="Выводы TRX не найдены" />
          } @else {
            <div class="nrg-mobile-only cf-cards">
              @for (w of wp.items; track w.id) {
                <nrg-card surface="container" padding="md">
                  <div class="cf-w-card">
                    <div class="cf-w-card__left">
                      <div class="cf-dep__id-row">
                        <span class="nrg-mono-sm nrg-text-primary cf-strong">#{{ w.id }}</span>
                        <span class="nrg-body-sm cf-strong nrg-truncate">
                          {{ w.username ? '@' + w.username : (w.firstName || '—') }}
                        </span>
                        <nrg-badge>{{ w.balanceType === 'GROUP' ? 'Групповой' : 'Личный' }}</nrg-badge>
                      </div>
                      <span class="nrg-label-sm nrg-text-muted">{{ w.createdAt | localDate: 'short' }}</span>
                      <div class="cf-w-card__meta">
                        <span class="nrg-label-sm nrg-text-secondary">
                          Комиссия: <span class="nrg-mono-sm">{{ w.feeSunAmount | trx }} TRX</span>
                        </span>
                        <nrg-copy-chip
                          [value]="w.receiveAddress"
                          [externalUrl]="w.receiveAddress ? 'https://tronscan.org/#/address/' + w.receiveAddress : null"
                        />
                        @if (w.txId) {
                          <nrg-copy-chip
                            [value]="w.txId"
                            linkText="Tx ↗"
                            [externalUrl]="'https://tronscan.org/#/transaction/' + w.txId"
                          />
                        }
                      </div>
                    </div>

                    <div class="cf-w-card__right">
                      <span class="nrg-mono-sm cf-strong nrg-text-loss">
                        -{{ w.sunAmount | trx }} TRX
                      </span>
                      <nrg-badge [tone]="w.status === 'COMPLETED' ? 'success' : w.status === 'FAILED' ? 'error' : 'warning'">
                        {{ w.status }}
                      </nrg-badge>
                    </div>
                  </div>
                </nrg-card>
              }
            </div>

            <div class="nrg-desktop-only">
              <nrg-data-table>
                <table>
                  <thead>
                    <tr>
                      <th>ID</th>
                      <th>Дата</th>
                      <th>Пользователь</th>
                      <th>Баланс</th>
                      <th class="num">Сумма (TRX)</th>
                      <th class="num">Комиссия</th>
                      <th>Статус</th>
                      <th>Получатель</th>
                      <th>Транзакция</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (w of wp.items; track w.id) {
                      <tr>
                        <td class="nrg-mono-sm nrg-text-primary">#{{ w.id }}</td>
                        <td class="nrg-mono-sm nrg-text-muted">{{ w.createdAt | localDate: 'short' }}</td>
                        <td>
                          {{ w.username ? '@' + w.username : '—' }}
                          @if (w.firstName) {
                            <span class="nrg-text-secondary">({{ w.firstName }})</span>
                          }
                        </td>
                        <td>
                          <nrg-badge>{{ w.balanceType === 'GROUP' ? 'Групповой' : 'Личный' }}</nrg-badge>
                        </td>
                        <td class="num nrg-text-loss">-{{ w.sunAmount | trx }}</td>
                        <td class="num nrg-text-secondary">{{ w.feeSunAmount | trx }}</td>
                        <td>
                          <nrg-badge [tone]="w.status === 'COMPLETED' ? 'success' : w.status === 'FAILED' ? 'error' : 'warning'">
                            {{ w.status }}
                          </nrg-badge>
                        </td>
                        <td>
                          <nrg-copy-chip
                            [value]="w.receiveAddress"
                            [externalUrl]="w.receiveAddress ? 'https://tronscan.org/#/address/' + w.receiveAddress : null"
                          />
                        </td>
                        <td>
                          <nrg-copy-chip
                            [value]="w.txId"
                            linkText="Tx ↗"
                            [externalUrl]="w.txId ? 'https://tronscan.org/#/transaction/' + w.txId : null"
                          />
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              </nrg-data-table>
            </div>

            <nrg-pagination
              [page]="wp.page"
              [totalPages]="wp.totalPages"
              [totalElements]="wp.totalElements"
              (pageChange)="page.set($event)"
            />
          }
        }
      }

      <!-- TAB 3: MANUAL BALANCE ADJUSTMENTS -->
      @if (activeTab() === 'manual') {
        @if (loading() && !manualPage()) {
          <nrg-skeleton [count]="3" [height]="80" />
        } @else if (manualPage(); as mp) {
          @if (mp.items.length === 0) {
            <nrg-empty-state icon="tune" title="Ручных корректировок не найдено" />
          } @else {
            <div class="cf-cards">
              @for (m of mp.items; track m.id) {
                <nrg-card surface="container" padding="md">
                  <div class="cf-manual">
                    <div class="cf-manual__top">
                      <div class="cf-dep__id-row">
                        <span class="nrg-body-sm cf-strong">{{ m.loginOrGroup }}</span>
                        <nrg-badge [tone]="m.balanceType === 'GROUP' ? 'primary' : 'neutral'">
                          {{ m.balanceType === 'GROUP' ? 'Групповой' : 'Личный' }}
                        </nrg-badge>
                      </div>
                      <nrg-badge
                        [tone]="m.deltaSun >= 0 ? 'success' : 'error'"
                        [mono]="true"
                      >
                        {{ m.deltaSun | trx: true }} TRX
                      </nrg-badge>
                    </div>
                    <div class="cf-manual__bottom">
                      <div class="cf-banner__amounts nrg-mono-sm">
                        <span class="nrg-text-secondary">{{ m.amountFromSun | trx }} TRX</span>
                        <span class="material-symbols-outlined cf-arrow-sm">arrow_forward</span>
                        <span>{{ m.amountToSun | trx }} TRX</span>
                      </div>
                      <span class="nrg-mono-sm nrg-text-muted">
                        {{ m.createdAt | localDate: 'full' }}
                        @if (m.changedByUsername) {
                          • &#64;{{ m.changedByUsername }}
                        }
                      </span>
                    </div>
                  </div>
                </nrg-card>
              }
            </div>

            <nrg-pagination
              [page]="mp.page"
              [totalPages]="mp.totalPages"
              [totalElements]="mp.totalElements"
              (pageChange)="page.set($event)"
            />
          }
        }
      }

      <nrg-deposit-retry-dialog
        [deposit]="retryTarget()"
        [ownerLabel]="retryTarget() ? formatDepositOwner(retryTarget()!) : '—'"
        [providers]="retryOptions()?.providers ?? []"
        [defaultProvider]="retryOptions()?.defaultProvider ?? null"
        [optionsLoading]="retryOptionsLoading()"
        [submitting]="retrySubmitting()"
        [errorMessage]="retryError()"
        (confirmed)="onConfirmRetry($event)"
        (closed)="closeRetryDialog()"
      />
    </div>
  `,
  styles: `
    .cf-page {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }

    .cf-search-row {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    @media (min-width: 768px) {
      .cf-search-row {
        flex-direction: row;
        align-items: center;
      }
    }

    .cf-search-wrap {
      position: relative;
      flex: 1;
    }

    .cf-search-icon {
      position: absolute;
      left: 10px;
      top: 50%;
      transform: translateY(-50%);
      font-size: 18px;
      color: var(--nrg-outline);
      pointer-events: none;
    }

    .cf-search-input {
      padding-left: 34px;
    }

    .cf-ex-controls {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }

    .cf-ex-pills {
      display: flex;
      gap: 6px;
    }

    .cf-ex-pill {
      height: 36px;
      padding: 0 12px;
      border-radius: var(--nrg-radius-md);
      border: 1px solid var(--nrg-border);
      background: var(--nrg-surface-container);
      color: var(--nrg-on-surface-variant);
      transition: all var(--nrg-motion-fast);
    }

    .cf-ex-pill--active {
      border-color: var(--nrg-primary-container);
      background: var(--nrg-primary-soft);
      color: var(--nrg-primary);
      font-weight: 600;
    }

    .cf-cards {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .cf-dep {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .cf-dep__head {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: 8px;
      cursor: pointer;
    }

    .cf-dep__id-col {
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 2px;
    }

    .cf-dep__id-row {
      display: flex;
      align-items: center;
      gap: 6px;
      min-width: 0;
      flex-wrap: wrap;
    }

    .cf-dep__right {
      display: flex;
      align-items: center;
      gap: 6px;
      flex-shrink: 0;
    }

    .cf-chevron {
      font-size: 18px;
      color: var(--nrg-outline);
    }

    .cf-strong {
      font-weight: 600;
    }

    .cf-banner {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 8px;
      padding: 10px 12px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-lowest);
      border: 1px solid var(--nrg-border-subtle);
      cursor: pointer;
    }

    .cf-banner__amounts {
      display: flex;
      align-items: center;
      gap: 6px;
      flex-wrap: wrap;
    }

    .cf-arrow {
      font-size: 16px;
      color: var(--nrg-on-surface-variant);
    }

    .cf-arrow-sm {
      font-size: 14px;
      color: var(--nrg-on-surface-variant);
    }

    .cf-action-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 8px;
      padding: 8px 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-primary-soft);
      border: 1px solid var(--nrg-primary-border);
    }

    .cf-btn-icon {
      font-size: 16px;
    }

    .cf-retry-notice {
      display: flex;
      align-items: flex-start;
      gap: 8px;
      padding: 8px 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-warning-soft);
      border: 1px solid var(--nrg-warning-border);
      color: var(--nrg-warning);
    }

    .cf-retry-notice__icon {
      font-size: 16px;
      flex-shrink: 0;
    }

    .cf-swap-grid {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 8px;
    }

    @media (min-width: 768px) {
      .cf-swap-grid {
        grid-template-columns: repeat(4, minmax(0, 1fr));
      }
    }

    .cf-mini {
      padding: 8px 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-low);
      border: 1px solid var(--nrg-border-subtle);
      display: flex;
      flex-direction: column;
      gap: 2px;
      min-width: 0;
    }

    .cf-trace {
      padding: 10px 12px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-low);
      border: 1px solid var(--nrg-border-subtle);
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    .cf-trace__step {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 8px;
    }

    .cf-trace__left {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 6px;
      min-width: 0;
    }

    .cf-step-num {
      width: 18px;
      height: 18px;
      border-radius: 9999px;
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface-variant);
      display: inline-flex;
      align-items: center;
      justify-content: center;
      font-size: 11px;
      flex-shrink: 0;
    }

    .cf-w-card {
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: 10px;
    }

    .cf-w-card__left {
      display: flex;
      flex-direction: column;
      gap: 6px;
      min-width: 0;
    }

    .cf-w-card__meta {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 6px;
    }

    .cf-w-card__right {
      display: flex;
      flex-direction: column;
      align-items: flex-end;
      gap: 6px;
      flex-shrink: 0;
    }

    .cf-manual {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    .cf-manual__top,
    .cf-manual__bottom {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 8px;
    }
  `,
})
export class CashflowPageComponent {
  private readonly api = inject(DashboardApiService);
  private readonly toast = inject(ToastService);
  private readonly destroyRef = inject(DestroyRef);
  readonly filterState = inject(FilterStateService);

  readonly activeTab = signal<CashflowTab>('deposits');
  readonly searchInput = signal('');
  readonly debouncedSearch = signal('');
  readonly exchangeProvider = signal('');
  readonly reloadTick = signal(0);
  readonly page = linkedSignal(() => {
    this.filterState.criteria();
    this.activeTab();
    this.debouncedSearch();
    this.exchangeProvider();
    return 0;
  });
  readonly loading = signal(true);

  readonly counts = signal<CashflowCounts | null>(null);
  readonly depositsPage = signal<PageResponse<DepositItem> | null>(null);
  readonly withdrawalsPage = signal<PageResponse<WithdrawalItem> | null>(null);
  readonly manualPage = signal<PageResponse<ManualAdjustmentItem> | null>(null);
  readonly expandedIds = signal<Set<number>>(new Set());

  readonly retryTarget = signal<DepositItem | null>(null);
  readonly retryOptions = signal<DepositRetryOptionsResponse | null>(null);
  readonly retryOptionsLoading = signal(false);
  readonly retrySubmitting = signal(false);
  readonly retryError = signal<string | null>(null);

  readonly exchangeProviders = [
    { id: '', label: 'Все' },
    { id: 'BYBIT', label: 'BYBIT' },
    { id: 'FIXEDFLOAT', label: 'FIXEDFLOAT' },
  ];

  private debounceTimer: ReturnType<typeof setTimeout> | null = null;
  private followUpRefreshTimer: ReturnType<typeof setTimeout> | null = null;
  private retryOptionsSub: Subscription | null = null;
  private retrySubmitSub: Subscription | null = null;

  readonly tabs = computed<NrgTabItem[]>(() => {
    const c = this.counts();
    return [
      { id: 'deposits', label: 'Депозиты', count: c ? c.deposits.toLocaleString('en-US') : null },
      { id: 'withdrawals', label: 'Выводы', count: c ? c.withdrawals.toLocaleString('en-US') : null },
      { id: 'manual', label: 'Ручные', count: c ? c.manualAdjustments : null },
    ];
  });

  constructor() {
    this.destroyRef.onDestroy(() => {
      if (this.debounceTimer) clearTimeout(this.debounceTimer);
      if (this.followUpRefreshTimer) clearTimeout(this.followUpRefreshTimer);
      this.retryOptionsSub?.unsubscribe();
      this.retrySubmitSub?.unsubscribe();
    });

    effect(() => {
      const c = this.filterState.criteria();
      const fromUtc = this.filterState.fromUtc();
      const toUtc = this.filterState.toUtc();
      this.api
        .getCashflowCounts({
          fromUtc,
          toUtc,
          loginsOrGroups: c.loginsOrGroups,
          firstName: c.firstName,
          balanceType: c.balanceType,
        })
        .subscribe({ next: (res) => this.counts.set(res) });
    });

    effect(() => {
      const c = this.filterState.criteria();
      const fromUtc = this.filterState.fromUtc();
      const toUtc = this.filterState.toUtc();
      const tab = this.activeTab();
      const q = this.debouncedSearch();
      const ex = this.exchangeProvider();
      const p = this.page();
      this.reloadTick();

      this.loading.set(true);
      const queryWindow = {
        fromUtc,
        toUtc,
        loginsOrGroups: c.loginsOrGroups,
        firstName: c.firstName,
        balanceType: c.balanceType,
        exchangeProvider: ex,
        q,
        page: p,
        size: 25,
      };

      if (tab === 'deposits') {
        this.api.getDeposits(queryWindow).subscribe({
          next: (res) => {
            this.depositsPage.set(res);
            if (p === 0 && res.items.length > 0 && this.expandedIds().size === 0) {
              this.expandedIds.set(new Set([res.items[0].id]));
            }
            this.loading.set(false);
          },
          error: () => this.loading.set(false),
        });
      } else if (tab === 'withdrawals') {
        this.api.getWithdrawals(queryWindow).subscribe({
          next: (res) => {
            this.withdrawalsPage.set(res);
            this.loading.set(false);
          },
          error: () => this.loading.set(false),
        });
      } else {
        this.api.getManualAdjustments(queryWindow).subscribe({
          next: (res) => {
            this.manualPage.set(res);
            this.loading.set(false);
          },
          error: () => this.loading.set(false),
        });
      }
    });
  }

  onTabChange(tab: string): void {
    this.activeTab.set(tab as CashflowTab);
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

  selectExchangeProvider(id: string): void {
    this.exchangeProvider.set(id);
    this.page.set(0);
  }

  refreshList(): void {
    this.reloadTick.update((n) => n + 1);
  }

  openRetryDialog(deposit: DepositItem, event?: Event): void {
    event?.stopPropagation();
    this.retryError.set(null);
    this.retryTarget.set(deposit);
    this.loadRetryOptions();
  }

  closeRetryDialog(): void {
    if (this.retrySubmitting()) return;
    this.retryTarget.set(null);
    this.retryError.set(null);
  }

  onConfirmRetry(payload: { depositId: number; provider: string }): void {
    if (this.retrySubmitting()) return;
    this.retrySubmitting.set(true);
    this.retryError.set(null);
    this.retrySubmitSub?.unsubscribe();

    this.retrySubmitSub = this.api.retryDeposit(payload.depositId, payload.provider).subscribe({
      next: (res) => {
        this.retrySubmitting.set(false);
        this.retryTarget.set(null);
        this.retryError.set(null);
        if (res.deposit) {
          this.patchDepositInList(res.deposit);
        }
        this.toast.show(res.message, 'success', 3500);
        this.scheduleFollowUpRefresh();
      },
      error: (err: unknown) => {
        this.retrySubmitting.set(false);
        const message = this.extractErrorMessage(err);
        this.retryError.set(message);
        if (err instanceof HttpErrorResponse && err.status === 409) {
          this.refreshList();
        }
      },
    });
  }

  private loadRetryOptions(): void {
    this.retryOptionsLoading.set(true);
    this.retryOptionsSub?.unsubscribe();
    this.retryOptionsSub = this.api.getDepositRetryOptions().subscribe({
      next: (res) => {
        this.retryOptions.set(res);
        this.retryOptionsLoading.set(false);
      },
      error: () => {
        this.retryOptionsLoading.set(false);
        if (!this.retryOptions()) {
          this.retryError.set('Не удалось загрузить список доступных провайдеров');
        }
      },
    });
  }

  private patchDepositInList(updated: DepositItem): void {
    this.depositsPage.update((page) => {
      if (!page) return page;
      return {
        ...page,
        items: page.items.map((item) => (item.id === updated.id ? updated : item)),
      };
    });
  }

  private scheduleFollowUpRefresh(): void {
    if (this.followUpRefreshTimer) clearTimeout(this.followUpRefreshTimer);
    this.followUpRefreshTimer = setTimeout(() => {
      this.followUpRefreshTimer = null;
      if (this.activeTab() === 'deposits') {
        this.refreshList();
      }
    }, 4000);
  }

  private extractErrorMessage(err: unknown): string {
    if (err instanceof HttpErrorResponse) {
      const body = err.error;
      if (body && typeof body === 'object' && typeof body.message === 'string' && body.message.trim()) {
        return body.message.trim();
      }
    }
    return 'Не удалось перезапустить депозит. Попробуйте позже.';
  }

  toggleExpand(id: number): void {
    this.expandedIds.update((set) => {
      const next = new Set(set);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  isExpanded(id: number): boolean {
    return this.expandedIds().has(id);
  }

  formatDepositOwner(d: DepositItem): string {
    const typeLabel = d.balanceType === 'GROUP' ? 'Групповой' : 'Личный';
    const name = d.balanceLabel || (d.username ? '@' + d.username : d.firstName || '—');
    return `${name} (${typeLabel})`;
  }

  depositStatusTone(status: string | null): 'success' | 'error' | 'warning' | 'neutral' {
    if (!status || status === 'COMPLETED' || status === 'USDT_ORDER_COMPLETED') return 'success';
    if (status.includes('FAILED') || status.includes('REVIEW') || status.includes('DISABLED')) {
      return 'error';
    }
    return 'warning';
  }
}
