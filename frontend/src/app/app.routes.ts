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
    path: 'shops/:id',
    loadComponent: () => import('./features/storefront/shop.page').then((m) => m.ShopPageComponent),
  },
  {
    path: 'cart',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () => import('./features/cart/cart.page').then((m) => m.CartPageComponent),
  },
  {
    path: 'checkout/:id',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/checkout/checkout.page').then((m) => m.CheckoutPageComponent),
  },
  {
    path: 'orders',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/checkout/orders.page').then((m) => m.OrdersPageComponent),
  },
  {
    path: 'membership',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/membership/membership.page').then((m) => m.MembershipPageComponent),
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
        path: 'orders',
        loadComponent: () =>
          import('./features/seller/seller-orders.page').then((m) => m.SellerOrdersPageComponent),
      },
      {
        path: 'coupons',
        data: { issuer: 'seller' },
        loadComponent: () =>
          import('./features/coupons/coupons.page').then((m) => m.CouponsPageComponent),
      },
      {
        path: 'shop',
        loadComponent: () =>
          import('./features/seller/shop-settings.page').then((m) => m.ShopSettingsPageComponent),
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
      {
        path: 'products/:id/stock',
        loadComponent: () =>
          import('./features/seller/product-stock.page').then((m) => m.ProductStockPageComponent),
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
      {
        path: 'mall',
        loadComponent: () =>
          import('./features/admin/admin-mall.page').then((m) => m.AdminMallPageComponent),
      },
      {
        path: 'actions',
        loadComponent: () =>
          import('./features/admin/admin-actions.page').then((m) => m.AdminActionsPageComponent),
      },
      {
        path: 'dead-letters',
        loadComponent: () =>
          import('./features/admin/admin-dead-letters.page').then(
            (m) => m.AdminDeadLettersPageComponent,
          ),
      },
      {
        path: 'coupons',
        data: { issuer: 'admin' },
        loadComponent: () =>
          import('./features/coupons/coupons.page').then((m) => m.CouponsPageComponent),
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
