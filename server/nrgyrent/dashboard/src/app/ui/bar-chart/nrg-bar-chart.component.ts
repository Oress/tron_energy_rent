import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';

export interface NrgBarDatum {
  key: string;
  label: string;
  value: number;
  tooltip?: string;
}

@Component({
  selector: 'nrg-bar-chart',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="nrg-chart" [class.nrg-chart--dense]="dense()">
      <div class="nrg-chart__plot-row" [style.height.px]="height()">
        @if (showYAxis()) {
          <div class="nrg-chart__yaxis nrg-mono-sm">
            <span>{{ yMax() }}</span>
            <span>{{ yMid() }}</span>
            <span>0</span>
          </div>
        }
        <div
          class="nrg-chart__bars"
          [style.grid-template-columns]="'repeat(' + data().length + ', minmax(0, 1fr))'"
        >
          @for (item of normalized(); track item.key) {
            <button
              type="button"
              class="nrg-chart__col"
              [attr.title]="item.tooltip"
              (mouseenter)="hoveredKey.set(item.key)"
              (mouseleave)="hoveredKey.set(null)"
              (focus)="hoveredKey.set(item.key)"
              (blur)="hoveredKey.set(null)"
            >
              <div
                class="nrg-chart__bar"
                [class.nrg-chart__bar--peak]="item.isPeak"
                [class.nrg-chart__bar--active]="hoveredKey() === item.key"
                [style.height.%]="item.pct"
              ></div>
            </button>
          }
        </div>
      </div>

      @if (showXLabels()) {
        <div
          class="nrg-chart__xlabels"
          [class.nrg-chart__xlabels--with-y]="showYAxis()"
          [style.grid-template-columns]="'repeat(' + data().length + ', minmax(0, 1fr))'"
        >
          @for (item of normalized(); track item.key) {
            <span
              class="nrg-label-sm"
              [class.nrg-chart__xlabel--peak]="item.isPeak"
            >
              {{ item.label }}
            </span>
          }
        </div>
      } @else if (axisMarkers().length) {
        <div class="nrg-chart__markers nrg-mono-sm">
          @for (marker of axisMarkers(); track marker) {
            <span>{{ marker }}</span>
          }
        </div>
      }

      @if (activeItem(); as active) {
        <div class="nrg-chart__readout nrg-mono-sm">
          {{ active.tooltip }}
        </div>
      }
    </div>
  `,
  styles: `
    :host {
      display: block;
    }

    .nrg-chart {
      position: relative;
    }

    .nrg-chart__plot-row {
      display: flex;
      align-items: flex-end;
      gap: 8px;
    }

    .nrg-chart__yaxis {
      display: flex;
      flex-direction: column;
      justify-content: space-between;
      height: 100%;
      min-width: 28px;
      text-align: right;
      color: var(--nrg-outline);
      user-select: none;
    }

    .nrg-chart__bars {
      flex: 1;
      display: grid;
      gap: 6px;
      align-items: end;
      height: 100%;
      padding: 6px 6px 0;
      border-bottom: 1px solid var(--nrg-border);
      border-left: 1px solid var(--nrg-border-subtle);
    }

    .nrg-chart--dense .nrg-chart__bars {
      gap: 3px;
      padding: 4px 2px 0;
      border-left: none;
    }

    .nrg-chart__col {
      display: flex;
      align-items: flex-end;
      justify-content: center;
      height: 100%;
      padding: 0;
      border: none;
      background: transparent;
      outline: none;
    }

    .nrg-chart__bar {
      width: 100%;
      max-width: 28px;
      min-height: 2px;
      border-radius: 4px 4px 0 0;
      background: var(--nrg-surface-highest);
      transition: height var(--nrg-motion-standard), background-color var(--nrg-motion-fast);
    }

    .nrg-chart--dense .nrg-chart__bar {
      max-width: none;
      border-radius: 3px 3px 0 0;
    }

    .nrg-chart__bar--peak {
      background: var(--nrg-primary-container);
    }

    .nrg-chart__bar--active {
      background: var(--nrg-primary);
    }

    .nrg-chart__xlabels {
      display: grid;
      gap: 6px;
      padding: 6px 6px 0;
      text-align: center;
      color: var(--nrg-on-surface-variant);
    }

    .nrg-chart__xlabels--with-y {
      padding-left: 42px;
    }

    .nrg-chart__xlabel--peak {
      color: var(--nrg-primary);
      font-weight: 600;
    }

    .nrg-chart__markers {
      display: flex;
      justify-content: space-between;
      margin-top: 6px;
      color: var(--nrg-outline);
    }

    .nrg-chart__readout {
      margin-top: 8px;
      padding: 4px 8px;
      border-radius: var(--nrg-radius-sm);
      background: var(--nrg-surface-container);
      border: 1px solid var(--nrg-border-subtle);
      color: var(--nrg-primary);
      text-align: center;
    }
  `,
})
export class NrgBarChartComponent {
  readonly data = input.required<NrgBarDatum[]>();
  readonly height = input(136);
  readonly showYAxis = input(true);
  readonly showXLabels = input(true);
  readonly axisMarkers = input<string[]>([]);
  readonly dense = input(false);

  readonly hoveredKey = signal<string | null>(null);

  readonly maxValue = computed(() => {
    const vals = this.data().map((d) => d.value);
    return Math.max(1, ...vals);
  });

  readonly yMax = computed(() => {
    const m = this.maxValue();
    return Math.ceil(m * 1.15);
  });

  readonly yMid = computed(() => Math.round(this.yMax() / 2));

  readonly normalized = computed(() => {
    const maxVal = this.maxValue();
    const scaleMax = this.yMax();
    const peakThreshold = maxVal * 0.88;
    return this.data().map((item) => ({
      ...item,
      pct: item.value <= 0 ? 2 : Math.max(4, Math.min(100, (item.value / scaleMax) * 100)),
      isPeak: item.value > 0 && item.value >= peakThreshold,
      tooltip: item.tooltip || `${item.label}: ${item.value.toFixed(1)}`,
    }));
  });

  readonly activeItem = computed(() => {
    const k = this.hoveredKey();
    if (!k) return null;
    return this.normalized().find((i) => i.key === k) ?? null;
  });
}
