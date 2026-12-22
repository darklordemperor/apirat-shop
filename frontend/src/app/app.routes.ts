import { Routes } from '@angular/router';
import { requireRole } from './core/auth/role.guard';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () =>
      import('./features/storefront/storefront.page').then((m) => m.StorefrontPageComponent),
  },
  {
    path: 'products/:slug',
    loadComponent: () =>
      import('./features/storefront/product-detail.page').then((m) => m.ProductDetailPageComponent),
  },
  {
    path: 'seller',
    canActivate: [requireRole('SELLER')],
    loadComponent: () =>
      import('./features/seller/seller-dashboard.page').then((m) => m.SellerDashboardPageComponent),
  },
  {
    path: 'admin',
    canActivate: [requireRole('ADMIN')],
    loadComponent: () =>
      import('./features/admin/admin-dashboard.page').then((m) => m.AdminDashboardPageComponent),
  },
  {
    path: 'unauthorized',
    loadComponent: () =>
      import('./features/auth/unauthorized.page').then((m) => m.UnauthorizedPageComponent),
  },
  {
    path: '**',
    redirectTo: '',
  },
];
