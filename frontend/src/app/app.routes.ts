import { Route, Routes } from '@angular/router';
import { requireRole } from './core/auth/role.guard';

/** The list of conversations with the open one in it. */
function chatRoute(side: 'customer' | 'shop'): Route {
  return {
    path: 'messages',
    title: 'แชต',
    data: { side },
    loadComponent: () => import('./features/chat/chat.page').then((m) => m.ChatPageComponent),
    children: [
      {
        path: ':id',
        data: { side },
        loadComponent: () =>
          import('./features/chat/chat-thread.component').then((m) => m.ChatThreadComponent),
      },
    ],
  };
}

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
    title: 'ตะกร้าสินค้า',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () => import('./features/cart/cart.page').then((m) => m.CartPageComponent),
  },
  {
    path: 'checkout/:id',
    title: 'ชำระเงิน',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/checkout/checkout.page').then((m) => m.CheckoutPageComponent),
  },
  {
    path: 'orders',
    title: 'คำสั่งซื้อของฉัน',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/checkout/orders.page').then((m) => m.OrdersPageComponent),
  },
  {
    path: 'orders/:id/receipt',
    title: 'ใบเสร็จรับเงิน',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/checkout/receipt.page').then((m) => m.ReceiptPageComponent),
  },
  {
    path: '',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/account/account-layout.page').then((m) => m.AccountLayoutPageComponent),
    children: [
      {
        path: 'membership',
        title: 'สมาชิก',
        loadComponent: () =>
          import('./features/membership/membership.page').then((m) => m.MembershipPageComponent),
      },
      {
        path: 'wallet',
        title: 'กระเป๋าเงิน',
        loadComponent: () =>
          import('./features/wallet/wallet.page').then((m) => m.WalletPageComponent),
      },
      {
        path: 'wishlist',
        title: 'รายการโปรด',
        loadComponent: () =>
          import('./features/wishlist/wishlist.page').then((m) => m.WishlistPageComponent),
      },
      chatRoute('customer'),
      {
        path: 'addresses',
        title: 'ที่อยู่จัดส่ง',
        loadComponent: () =>
          import('./features/account/addresses.page').then((m) => m.AddressesPageComponent),
      },
      {
        path: 'security',
        title: 'ความปลอดภัยและข้อมูลของฉัน',
        loadComponent: () =>
          import('./features/account/security.page').then((m) => m.SecurityPageComponent),
      },
    ],
  },
  {
    path: 'notifications',
    title: 'การแจ้งเตือน',
    canActivate: [requireRole('CUSTOMER', 'SELLER', 'ADMIN')],
    loadComponent: () =>
      import('./features/notifications/notifications.page').then(
        (m) => m.NotificationsPageComponent,
      ),
  },
  {
    path: 'sell',
    title: 'เปิดร้าน',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/seller/apply-seller.page').then((m) => m.ApplySellerPageComponent),
  },
  {
    path: 'seller',
    title: 'Seller Center',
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
        title: 'คำสั่งซื้อของร้าน',
        loadComponent: () =>
          import('./features/seller/seller-orders.page').then((m) => m.SellerOrdersPageComponent),
      },
      {
        path: 'reviews',
        title: 'รีวิวของร้าน',
        loadComponent: () =>
          import('./features/seller/seller-reviews.page').then((m) => m.SellerReviewsPageComponent),
      },
      chatRoute('shop'),
      {
        path: 'earnings',
        title: 'รายได้ของร้าน',
        loadComponent: () =>
          import('./features/seller/seller-earnings.page').then(
            (m) => m.SellerEarningsPageComponent,
          ),
      },
      {
        path: 'coupons',
        title: 'คูปองของร้าน',
        data: { issuer: 'seller' },
        loadComponent: () =>
          import('./features/coupons/coupons.page').then((m) => m.CouponsPageComponent),
      },
      {
        path: 'shop',
        title: 'ข้อมูลร้าน',
        loadComponent: () =>
          import('./features/seller/shop-settings.page').then((m) => m.ShopSettingsPageComponent),
      },
      {
        path: 'products/new',
        title: 'เพิ่มสินค้า',
        loadComponent: () =>
          import('./features/seller/product-editor.page').then((m) => m.ProductEditorPageComponent),
      },
      {
        path: 'products/csv',
        title: 'เพิ่มและแก้ไขสินค้าด้วยไฟล์',
        loadComponent: () =>
          import('./features/seller/product-csv.page').then((m) => m.ProductCsvPageComponent),
      },
      {
        path: 'products/:id',
        title: 'แก้ไขสินค้า',
        loadComponent: () =>
          import('./features/seller/product-editor.page').then((m) => m.ProductEditorPageComponent),
      },
      {
        path: 'products/:id/stock',
        title: 'สต็อกสินค้า',
        loadComponent: () =>
          import('./features/seller/product-stock.page').then((m) => m.ProductStockPageComponent),
      },
    ],
  },
  {
    path: 'admin',
    title: 'จัดการแพลตฟอร์ม',
    canActivate: [requireRole('ADMIN')],
    loadComponent: () =>
      import('./features/admin/admin-dashboard.page').then((m) => m.AdminDashboardPageComponent),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'seller-applications' },
      {
        path: 'seller-applications',
        title: 'ใบสมัครร้านค้า',
        loadComponent: () =>
          import('./features/admin/admin-applications.page').then(
            (m) => m.AdminApplicationsPageComponent,
          ),
      },
      {
        path: 'users',
        title: 'ผู้ใช้',
        loadComponent: () =>
          import('./features/admin/admin-users.page').then((m) => m.AdminUsersPageComponent),
      },
      {
        path: 'products',
        title: 'สินค้า',
        loadComponent: () =>
          import('./features/admin/admin-products.page').then((m) => m.AdminProductsPageComponent),
      },
      {
        path: 'categories',
        title: 'หมวดหมู่สินค้า',
        loadComponent: () =>
          import('./features/admin/admin-categories.page').then(
            (m) => m.AdminCategoriesPageComponent,
          ),
      },
      {
        path: 'orders',
        title: 'คำสั่งซื้อทั้งหมด',
        loadComponent: () =>
          import('./features/admin/admin-orders.page').then((m) => m.AdminOrdersPageComponent),
      },
      {
        path: 'mall',
        title: 'Apirat Mall',
        loadComponent: () =>
          import('./features/admin/admin-mall.page').then((m) => m.AdminMallPageComponent),
      },
      {
        path: 'returns',
        title: 'คำขอคืนสินค้า',
        loadComponent: () =>
          import('./features/admin/admin-returns.page').then((m) => m.AdminReturnsPageComponent),
      },
      {
        path: 'actions',
        title: 'ประวัติการทำงานของผู้ดูแล',
        loadComponent: () =>
          import('./features/admin/admin-actions.page').then((m) => m.AdminActionsPageComponent),
      },
      {
        path: 'dead-letters',
        title: 'เหตุการณ์ที่ล้มเหลว',
        loadComponent: () =>
          import('./features/admin/admin-dead-letters.page').then(
            (m) => m.AdminDeadLettersPageComponent,
          ),
      },
      {
        path: 'coupons',
        title: 'คูปองแพลตฟอร์ม',
        data: { issuer: 'admin' },
        loadComponent: () =>
          import('./features/coupons/coupons.page').then((m) => m.CouponsPageComponent),
      },
    ],
  },
  {
    path: 'unauthorized',
    title: 'ไม่มีสิทธิ์เข้าถึง',
    loadComponent: () =>
      import('./features/auth/unauthorized.page').then((m) => m.UnauthorizedPageComponent),
  },
  {
    path: '**',
    title: 'ไม่พบหน้านี้',
    loadComponent: () =>
      import('./features/storefront/not-found.page').then((m) => m.NotFoundPageComponent),
  },
];
