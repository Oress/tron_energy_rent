import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { NrgToastHostComponent } from './ui';

@Component({
  selector: 'nrg-root',
  standalone: true,
  imports: [RouterOutlet, NrgToastHostComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <router-outlet />
    <nrg-toast-host />
  `,
})
export class App {}
