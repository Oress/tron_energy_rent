import { ChangeDetectionStrategy, Component } from '@angular/core';

@Component({
  selector: 'nrg-data-table',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="nrg-table-wrap">
      <ng-content />
    </div>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }

    .nrg-table-wrap {
      width: 100%;
      overflow-x: auto;
      border-radius: var(--nrg-radius-lg);
      border: 1px solid var(--nrg-border);
      background: var(--nrg-surface-low);
    }

    :host ::ng-deep table {
      width: 100%;
      border-collapse: collapse;
      text-align: left;
      font-size: 13px;
    }

    :host ::ng-deep thead th {
      position: sticky;
      top: 0;
      z-index: 1;
      padding: 10px 12px;
      background: var(--nrg-surface-dim);
      border-bottom: 1px solid var(--nrg-border);
      color: var(--nrg-on-surface-variant);
      font-family: var(--nrg-font-body);
      font-size: 11px;
      font-weight: 600;
      letter-spacing: 0.03em;
      text-transform: uppercase;
      white-space: nowrap;
    }

    :host ::ng-deep tbody td {
      padding: 10px 12px;
      border-bottom: 1px solid var(--nrg-border-subtle);
      color: var(--nrg-on-surface);
      vertical-align: middle;
      white-space: nowrap;
    }

    :host ::ng-deep tbody tr:last-child td {
      border-bottom: none;
    }

    :host ::ng-deep tbody tr:hover {
      background: rgba(38, 42, 51, 0.55);
    }

    :host ::ng-deep tbody tr.clickable {
      cursor: pointer;
    }

    :host ::ng-deep .num {
      text-align: right;
      font-family: var(--nrg-font-mono);
      font-variant-numeric: tabular-nums;
    }
  `,
})
export class NrgDataTableComponent {}
