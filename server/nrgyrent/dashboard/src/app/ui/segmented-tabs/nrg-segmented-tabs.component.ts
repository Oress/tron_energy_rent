import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

export interface NrgTabItem {
  id: string;
  label: string;
  count?: number | string | null;
}

@Component({
  selector: 'nrg-segmented-tabs',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="nrg-tabs-scroll nrg-no-scrollbar">
      <div class="nrg-tabs" [class.nrg-tabs--stretch]="stretch()" role="tablist">
        @for (tab of tabs(); track tab.id) {
          <button
            type="button"
            role="tab"
            [attr.aria-selected]="activeId() === tab.id"
            class="nrg-tab"
            [class.nrg-tab--active]="activeId() === tab.id"
            (click)="selectTab(tab.id)"
          >
            <span class="nrg-truncate">{{ tab.label }}</span>
            @if (tab.count !== undefined && tab.count !== null) {
              <span class="nrg-tab__count nrg-tabular">({{ tab.count }})</span>
            }
          </button>
        }
      </div>
    </div>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }

    .nrg-tabs-scroll {
      overflow-x: auto;
      max-width: 100%;
    }

    .nrg-tabs {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 4px;
      border-radius: var(--nrg-radius-lg);
      background: var(--nrg-surface-low);
      border: 1px solid var(--nrg-border);
      min-width: max-content;
    }

    .nrg-tabs--stretch {
      display: flex;
      width: 100%;
      min-width: 0;
    }

    .nrg-tab {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      gap: 4px;
      padding: 6px 12px;
      border-radius: var(--nrg-radius-md);
      border: none;
      background: transparent;
      color: var(--nrg-on-surface-variant);
      font-family: var(--nrg-font-body);
      font-size: 12px;
      line-height: 16px;
      font-weight: 500;
      white-space: nowrap;
      min-width: 0;
      transition:
        background-color var(--nrg-motion-fast),
        color var(--nrg-motion-fast),
        transform var(--nrg-motion-fast);
    }

    .nrg-tabs--stretch .nrg-tab {
      flex: 1 1 0;
    }

    .nrg-tab:hover:not(.nrg-tab--active) {
      background: var(--nrg-surface-high);
      color: var(--nrg-on-surface);
    }

    .nrg-tab:active {
      transform: scale(0.98);
    }

    .nrg-tab--active {
      background: var(--nrg-primary-container);
      color: var(--nrg-on-primary-fixed);
      font-weight: 600;
    }

    .nrg-tab__count {
      font-family: var(--nrg-font-mono);
      font-size: 11px;
      opacity: 0.9;
    }
  `,
})
export class NrgSegmentedTabsComponent {
  readonly tabs = input.required<NrgTabItem[]>();
  readonly activeId = input.required<string>();
  readonly stretch = input(true);
  readonly activeChange = output<string>();

  selectTab(id: string): void {
    if (id !== this.activeId()) {
      this.activeChange.emit(id);
    }
  }
}
