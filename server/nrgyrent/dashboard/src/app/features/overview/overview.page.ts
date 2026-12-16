import {
  ChangeDetectionStrategy,
  Component,
  effect,
  inject,
  signal,
} from '@angular/core';
import { OverviewResponse } from '../../core/models/dashboard.models';
import { TrxPipe } from '../../core/pipes/trx.pipe';
import { DashboardApiService } from '../../core/services/dashboard-api.service';
import { FilterStateService } from '../../core/services/filter-state.service';
import {
  NrgBadgeComponent,
  NrgCardComponent,
  NrgKpiTileComponent,
  NrgSkeletonComponent,
} from '../../ui';

@Component({
  selector: 'nrg-overview-page',
  standalone: true,
  imports: [
    TrxPipe,
    NrgCardComponent,
    NrgBadgeComponent,
    NrgKpiTileComponent,
    NrgSkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="ov-page">
      @if (loading() && !data()) {
        <nrg-skeleton [count]="4" [height]="120" />
      } @else if (data(); as d) {
        <!-- 1. Hero P&L & Net System Liquidity Card -->
        <nrg-card surface="low" padding="lg">
          <div class="ov-hero">
            <div class="ov-hero__top">
              <span class="nrg-label-md nrg-text-secondary">
                Прибыль ({{ filterState.periodLabel() }})
              </span>
              <nrg-badge [tone]="d.amlProfitSun >= 0 ? 'success' : 'error'" [mono]="true">
                AML: {{ d.amlProfitSun | trx: true }} TRX
              </nrg-badge>
            </div>

            <div
              class="ov-hero__value nrg-mono-lg"
              [class.nrg-text-profit]="d.totalProfitSun >= 0"
              [class.nrg-text-loss]="d.totalProfitSun < 0"
            >
              {{ d.totalProfitSun | trx: true }}
              <span class="ov-hero__unit">TRX</span>
            </div>

            <div class="ov-liquidity-strip">
              <div class="ov-liquidity-strip__row">
                <span class="nrg-label-md nrg-text-secondary">Свободный остаток</span>
                <span
                  class="nrg-mono-md ov-liquidity-strip__val"
                  [class.nrg-text-profit]="d.netLiquiditySun >= 0"
                  [class.nrg-text-loss]="d.netLiquiditySun < 0"
                >
                  {{ d.netLiquiditySun | trx: true }} <span class="ov-unit-sm">TRX</span>
                </span>
              </div>
              <p class="nrg-label-sm nrg-text-muted ov-liquidity-strip__sub">
                Чистая ликвидность (активы пулов − обязательства)
              </p>
            </div>
          </div>
        </nrg-card>

        <!-- 2. Live Provider & Wallet Liquidity Grid -->
        <section class="ov-section">
          <div class="ov-section__head">
            <h2 class="nrg-title-md ov-section__title">Ликвидность провайдеров и кошельков</h2>
            <span class="nrg-label-sm nrg-text-muted">{{ d.providers.length }} источников</span>
          </div>
          <div class="ov-providers-grid">
            @for (p of d.providers; track p.key) {
              <nrg-kpi-tile
                [label]="p.label"
                [value]="p.balanceSun | trx"
                unit="TRX"
                [statusDot]="p.low ? 'none' : 'ok'"
                [badgeText]="p.low ? 'Low' : ''"
                [tone]="p.low ? 'alert' : 'default'"
                [valueTone]="p.low ? 'loss' : 'default'"
              />
            }
          </div>
        </section>

        <!-- 3. Liabilities & Period Cashflow Card -->
        <nrg-card surface="low" padding="none">
          <div class="ov-split-block">
            <div class="ov-section__head">
              <span class="nrg-label-md nrg-text-secondary">Обязательства</span>
              <span class="nrg-label-sm nrg-text-muted">Live</span>
            </div>
            <div class="ov-liabilities-grid">
              <div class="ov-inline-metric">
                <span class="nrg-body-sm nrg-text-secondary nrg-truncate">Сумма балансов юзеров:</span>
                <span class="nrg-mono-sm ov-inline-metric__val">
                  {{ d.userBalancesTotalSun | trx }} <span class="ov-unit-xs">TRX</span>
                </span>
              </div>
              <div class="ov-inline-metric">
                <span class="nrg-body-sm nrg-text-secondary nrg-truncate">Реф. в ожидании:</span>
                <span class="nrg-mono-sm ov-inline-metric__val">
                  {{ d.pendingRefPayoutsSun | trx }} <span class="ov-unit-xs">TRX</span>
                </span>
              </div>
            </div>
          </div>

          <div class="ov-divider"></div>

          <div class="ov-split-block">
            <span class="nrg-label-md nrg-text-secondary">
              Обороты ({{ filterState.periodLabel() }})
            </span>
            <div class="ov-turnovers-grid">
              <nrg-kpi-tile
                [compact]="true"
                label="Сумма депозитов"
                [value]="(filterState.criteria().preset === 'all' ? d.depositsAllTimeSun : d.depositsPeriodSun) | trx"
                unit="TRX"
              />
              <nrg-kpi-tile
                [compact]="true"
                label="Комиссия поставщиков"
                [value]="d.providerFeeSun | trx"
                unit="TRX"
              />
              <nrg-kpi-tile
                [compact]="true"
                label="Реф. выплаты"
                [value]="d.refPayoutsSun | trx"
                unit="TRX"
              />
              <nrg-kpi-tile
                [compact]="true"
                label="Остаток реф. программ"
                [value]="d.refProfitRemainderSun | trx"
                unit="TRX"
              />
            </div>
          </div>
        </nrg-card>
      }
    </div>
  `,
  styles: `
    .ov-page {
      display: flex;
      flex-direction: column;
      gap: 12px;
    }

    .ov-hero {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .ov-hero__top {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }

    .ov-hero__value {
      font-size: 24px;
      line-height: 30px;
      white-space: nowrap;
    }

    @media (min-width: 768px) {
      .ov-hero__value {
        font-size: 28px;
        line-height: 34px;
      }
    }

    .ov-hero__unit {
      font-size: 14px;
      font-weight: 600;
      opacity: 0.9;
    }

    .ov-liquidity-strip {
      padding: 10px 12px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-border-subtle);
      display: flex;
      flex-direction: column;
      gap: 4px;
    }

    .ov-liquidity-strip__row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }

    .ov-liquidity-strip__val {
      font-weight: 600;
      white-space: nowrap;
    }

    .ov-liquidity-strip__sub {
      margin: 0;
    }

    .ov-unit-sm {
      font-size: 11px;
      font-weight: 500;
    }

    .ov-unit-xs {
      font-size: 11px;
      color: var(--nrg-on-surface-variant);
    }

    .ov-section {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    .ov-section__head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }

    .ov-section__head--wrap {
      flex-wrap: wrap;
    }

    .ov-section__title {
      margin: 0;
    }

    .ov-providers-grid {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 10px;
    }

    @media (min-width: 768px) {
      .ov-providers-grid {
        grid-template-columns: repeat(3, minmax(0, 1fr));
      }
    }

    @media (min-width: 1024px) {
      .ov-providers-grid {
        grid-template-columns: repeat(6, minmax(0, 1fr));
      }
    }

    .ov-split-block {
      padding: 12px;
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    .ov-divider {
      height: 1px;
      background: var(--nrg-border-subtle);
    }

    .ov-liabilities-grid {
      display: grid;
      grid-template-columns: 1fr;
      gap: 8px;
    }

    @media (min-width: 640px) {
      .ov-liabilities-grid {
        grid-template-columns: 1fr 1fr;
      }
    }

    .ov-inline-metric {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
      padding: 8px 10px;
      border-radius: var(--nrg-radius-md);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-border-subtle);
      min-width: 0;
    }

    .ov-inline-metric__val {
      font-weight: 600;
      white-space: nowrap;
      flex-shrink: 0;
    }

    .ov-turnovers-grid {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 8px;
    }

    @media (min-width: 1024px) {
      .ov-turnovers-grid {
        grid-template-columns: repeat(4, minmax(0, 1fr));
      }
    }
  `,
})
export class OverviewPageComponent {
  private readonly api = inject(DashboardApiService);
  readonly filterState = inject(FilterStateService);

  readonly loading = signal(true);
  readonly data = signal<OverviewResponse | null>(null);

  constructor() {
    effect(() => {
      const from = this.filterState.fromUtc();
      const to = this.filterState.toUtc();
      this.loading.set(true);
      this.api.getOverview(from, to).subscribe({
        next: (resp) => {
          this.data.set(resp);
          this.loading.set(false);
        },
        error: () => this.loading.set(false),
      });
    });
  }
}
