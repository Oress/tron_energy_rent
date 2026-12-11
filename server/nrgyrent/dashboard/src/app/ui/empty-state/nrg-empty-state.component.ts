import { ChangeDetectionStrategy, Component, input } from '@angular/core';

@Component({
  selector: 'nrg-empty-state',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="nrg-empty">
      <span class="material-symbols-outlined nrg-empty__icon">{{ icon() }}</span>
      <p class="nrg-title-md nrg-empty__title">{{ title() }}</p>
      @if (description()) {
        <p class="nrg-body-sm nrg-empty__desc">{{ description() }}</p>
      }
      <ng-content />
    </div>
  `,
  styles: `
    .nrg-empty {
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      text-align: center;
      gap: 8px;
      padding: 32px 16px;
      border-radius: var(--nrg-radius-lg);
      background: var(--nrg-surface-low);
      border: 1px dashed var(--nrg-border);
    }

    .nrg-empty__icon {
      font-size: 32px;
      color: var(--nrg-outline);
    }

    .nrg-empty__title {
      margin: 0;
      color: var(--nrg-on-surface);
    }

    .nrg-empty__desc {
      margin: 0;
      max-width: 380px;
      color: var(--nrg-outline);
    }
  `,
})
export class NrgEmptyStateComponent {
  readonly icon = input('inbox');
  readonly title = input('Нет данных');
  readonly description = input('');
}
