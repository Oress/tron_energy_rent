import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

@Component({
  selector: 'nrg-skeleton',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="nrg-skel-stack">
      @for (i of items(); track i) {
        <div class="nrg-skel" [style.height.px]="height()"></div>
      }
    </div>
  `,
  styles: `
    .nrg-skel-stack {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }

    .nrg-skel {
      width: 100%;
      border-radius: var(--nrg-radius-lg);
      background: linear-gradient(
        90deg,
        var(--nrg-surface-low) 25%,
        var(--nrg-surface-high) 50%,
        var(--nrg-surface-low) 75%
      );
      background-size: 200% 100%;
      animation: nrg-shimmer 1.4s ease-in-out infinite;
      border: 1px solid var(--nrg-border-subtle);
    }
  `,
})
export class NrgSkeletonComponent {
  readonly count = input(3);
  readonly height = input(88);
  readonly items = computed(() => Array.from({ length: this.count() }, (_, idx) => idx));
}
