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
    path: 'sell',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/seller/apply-seller.page').then((m) => m.ApplySellerPageComponent),
  },
  {
    path: 'seller',
    canActivate: [requireRole('SELLER')],
    children: [
      {
        path: '',
        loadComponent: () =>
          import('./features/seller/seller-dashboard.page').then(
            (m) => m.SellerDashboardPageComponent,
          ),
      },
      {
        path: 'products/new',
        loadComponent: () =>
          import('./features/seller/product-editor.page').then((m) => m.ProductEditorPageComponent),
      },
      {
        path: 'products/:id',
        loadComponent: () =>
          import('./features/seller/product-editor.page').then((m) => m.ProductEditorPageComponent),
      },
    ],
  },
  {
    path: 'admin',
    canActivate: [requireRole('ADMIN')],
    loadComponent: () =>
      import('./features/admin/admin-dashboard.page').then((m) => m.AdminDashboardPageComponent),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'seller-applications' },
      {
        path: 'seller-applications',
        loadComponent: () =>
          import('./features/admin/admin-applications.page').then(
            (m) => m.AdminApplicationsPageComponent,
          ),
      },
      {
        path: 'users',
        loadComponent: () =>
          import('./features/admin/admin-users.page').then((m) => m.AdminUsersPageComponent),
      },
      {
        path: 'products',
        loadComponent: () =>
          import('./features/admin/admin-products.page').then((m) => m.AdminProductsPageComponent),
      },
    ],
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
