import { Routes } from '@angular/router';
import { authGuard, guestGuard } from './core/guards/auth.guard';
import { NrgAppShellComponent } from './ui';

export const routes: Routes = [
  {
    path: 'login',
    title: 'Вход',
    canActivate: [guestGuard],
    loadComponent: () =>
      import('./features/login/login.page').then((m) => m.LoginPageComponent),
  },
  {
    path: '',
    title: 'Flash Tron Rent',
    component: NrgAppShellComponent,
    canActivate: [authGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'overview' },
      {
        path: 'overview',
        loadComponent: () =>
          import('./features/overview/overview.page').then((m) => m.OverviewPageComponent),
      },
      {
        path: 'orders',
        loadComponent: () =>
          import('./features/orders/orders.page').then((m) => m.OrdersPageComponent),
      },
      {
        path: 'orders/inspect',
        loadComponent: () =>
          import('./features/order-inspector/order-inspector.page').then(
            (m) => m.OrderInspectorPageComponent,
          ),
      },
      {
        path: 'orders/inspect/:query',
        loadComponent: () =>
          import('./features/order-inspector/order-inspector.page').then(
            (m) => m.OrderInspectorPageComponent,
          ),
      },
      {
        path: 'cashflow',
        loadComponent: () =>
          import('./features/cashflow/cashflow.page').then((m) => m.CashflowPageComponent),
      },
      {
        path: 'users',
        loadComponent: () =>
          import('./features/users/users.page').then((m) => m.UsersPageComponent),
      },
      {
        path: 'aml',
        loadComponent: () =>
          import('./features/aml/aml.page').then((m) => m.AmlPageComponent),
      },
    ],
  },
  { path: '**', redirectTo: 'overview' },
];
