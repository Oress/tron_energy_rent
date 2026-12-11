import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { NrgButtonComponent } from '../button/nrg-button.component';

@Component({
  selector: 'nrg-pagination',
  standalone: true,
  imports: [NrgButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (totalPages() > 1) {
      <div class="nrg-pager">
        <span class="nrg-mono-sm nrg-text-muted">
          Стр. {{ page() + 1 }} / {{ totalPages() }} • Всего {{ totalElements().toLocaleString('en-US') }}
        </span>
        <div class="nrg-pager__actions">
          <nrg-button
            size="sm"
            variant="secondary"
            [disabled]="page() <= 0"
            (clicked)="pageChange.emit(page() - 1)"
          >
            <span class="material-symbols-outlined nrg-pager__icon">chevron_left</span>
            <span>Назад</span>
          </nrg-button>
          <nrg-button
            size="sm"
            variant="secondary"
            [disabled]="page() + 1 >= totalPages()"
            (clicked)="pageChange.emit(page() + 1)"
          >
            <span>Далее</span>
            <span class="material-symbols-outlined nrg-pager__icon">chevron_right</span>
          </nrg-button>
        </div>
      </div>
    }
  `,
  styles: `
    .nrg-pager {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 10px;
      padding: 10px 12px;
      border-radius: var(--nrg-radius-lg);
      background: var(--nrg-surface-low);
      border: 1px solid var(--nrg-border);
    }

    .nrg-pager__actions {
      display: flex;
      align-items: center;
      gap: 8px;
    }

    .nrg-pager__icon {
      font-size: 16px;
    }
  `,
})
export class NrgPaginationComponent {
  readonly page = input.required<number>();
  readonly totalPages = input.required<number>();
  readonly totalElements = input.required<number>();
  readonly pageChange = output<number>();
  readonly hasMore = computed(() => this.page() + 1 < this.totalPages());
}
