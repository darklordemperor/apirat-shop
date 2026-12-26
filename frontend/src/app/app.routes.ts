import { Route, Routes } from '@angular/router';
import { requireRole, requireShop } from './core/auth/role.guard';

/** The list of conversations with the open one in it. */
function chatRoute(side: 'customer' | 'shop'): Route {
  return {
    path: 'messages',
    title: $localize`แชต`,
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
    path: 'compare',
    title: $localize`เปรียบเทียบสินค้า`,
    loadComponent: () =>
      import('./features/storefront/compare.page').then((m) => m.ComparePageComponent),
  },
  {
    path: 'cart',
    title: $localize`ตะกร้าสินค้า`,
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () => import('./features/cart/cart.page').then((m) => m.CartPageComponent),
  },
  {
    path: 'checkout',
    title: $localize`ยืนยันคำสั่งซื้อ`,
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/cart/confirm-order.page').then((m) => m.ConfirmOrderPageComponent),
  },
  {
    path: 'checkout/:id',
    title: $localize`ชำระเงิน`,
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/checkout/checkout.page').then((m) => m.CheckoutPageComponent),
  },
  {
    path: 'orders',
    title: $localize`คำสั่งซื้อของฉัน`,
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/checkout/orders.page').then((m) => m.OrdersPageComponent),
  },
  {
    path: 'orders/:id/receipt',
    title: $localize`ใบเสร็จรับเงิน`,
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/checkout/receipt.page').then((m) => m.ReceiptPageComponent),
  },
  {
    path: 'orders/:id/review',
    title: $localize`รีวิวสินค้าที่ได้รับ`,
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/checkout/order-review.page').then((m) => m.OrderReviewPageComponent),
  },
  {
    path: 'orders/:id/tax-invoice',
    title: $localize`ใบกำกับภาษี`,
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/checkout/tax-invoice.page').then((m) => m.TaxInvoicePageComponent),
  },
  {
    path: '',
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/account/account-layout.page').then((m) => m.AccountLayoutPageComponent),
    children: [
      {
        path: 'membership',
        title: $localize`สมาชิก`,
        loadComponent: () =>
          import('./features/membership/membership.page').then((m) => m.MembershipPageComponent),
      },
      {
        path: 'wallet',
        title: $localize`กระเป๋าเงิน`,
        loadComponent: () =>
          import('./features/wallet/wallet.page').then((m) => m.WalletPageComponent),
      },
      {
        path: 'wishlist',
        title: $localize`รายการโปรด`,
        loadComponent: () =>
          import('./features/wishlist/wishlist.page').then((m) => m.WishlistPageComponent),
      },
      {
        path: 'following',
        title: $localize`ร้านที่ติดตาม`,
        loadComponent: () =>
          import('./features/following/following.page').then((m) => m.FollowingPageComponent),
      },
      chatRoute('customer'),
      {
        path: 'addresses',
        title: $localize`ที่อยู่จัดส่ง`,
        loadComponent: () =>
          import('./features/account/addresses.page').then((m) => m.AddressesPageComponent),
      },
      {
        path: 'points',
        title: $localize`แต้มสะสม`,
        loadComponent: () =>
          import('./features/account/points.page').then((m) => m.PointsPageComponent),
      },
      {
        path: 'coupons',
        title: $localize`คูปองของฉัน`,
        loadComponent: () =>
          import('./features/coupons/my-coupons.page').then((m) => m.MyCouponsPageComponent),
      },
      {
        path: 'security',
        title: $localize`ความปลอดภัยและข้อมูลของฉัน`,
        loadComponent: () =>
          import('./features/account/security.page').then((m) => m.SecurityPageComponent),
      },
    ],
  },
  {
    path: 'notifications',
    title: $localize`การแจ้งเตือน`,
    canActivate: [requireRole('CUSTOMER', 'SELLER', 'ADMIN')],
    loadComponent: () =>
      import('./features/notifications/notifications.page').then(
        (m) => m.NotificationsPageComponent,
      ),
  },
  {
    path: 'staff-invitations',
    title: $localize`งานในร้าน`,
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/seller/staff-invitations.page').then(
        (m) => m.StaffInvitationsPageComponent,
      ),
  },
  {
    path: 'sell',
    title: $localize`เปิดร้าน`,
    canActivate: [requireRole('CUSTOMER')],
    loadComponent: () =>
      import('./features/seller/apply-seller.page').then((m) => m.ApplySellerPageComponent),
  },
  {
    path: 'seller',
    title: 'Seller Center',
    canActivate: [requireShop('ANY')],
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
        canActivate: [requireShop('ORDERS')],
        title: $localize`คำสั่งซื้อของร้าน`,
        loadComponent: () =>
          import('./features/seller/seller-orders.page').then((m) => m.SellerOrdersPageComponent),
      },
      {
        path: 'orders/ship',
        canActivate: [requireShop('ORDERS')],
        title: $localize`จัดส่งหลายรายการ`,
        loadComponent: () =>
          import('./features/seller/ship-orders.page').then((m) => m.ShipOrdersPageComponent),
      },
      {
        path: 'reviews',
        canActivate: [requireShop('CHAT')],
        title: $localize`รีวิวของร้าน`,
        loadComponent: () =>
          import('./features/seller/seller-reviews.page').then((m) => m.SellerReviewsPageComponent),
      },
      {
        path: 'questions',
        canActivate: [requireShop('CHAT')],
        title: $localize`คำถามเรื่องสินค้า`,
        loadComponent: () =>
          import('./features/seller/seller-questions.page').then(
            (m) => m.SellerQuestionsPageComponent,
          ),
      },
      { ...chatRoute('shop'), canActivate: [requireShop('CHAT')] },
      {
        path: 'earnings',
        canActivate: [requireShop()],
        title: $localize`รายได้ของร้าน`,
        loadComponent: () =>
          import('./features/seller/seller-earnings.page').then(
            (m) => m.SellerEarningsPageComponent,
          ),
      },
      {
        path: 'tax-invoices',
        canActivate: [requireShop()],
        title: $localize`ใบกำกับภาษีของร้าน`,
        loadComponent: () =>
          import('./features/seller/seller-tax-invoices.page').then(
            (m) => m.SellerTaxInvoicesPageComponent,
          ),
      },
      {
        path: 'coupons',
        canActivate: [requireShop('COUPONS')],
        title: $localize`คูปองของร้าน`,
        data: { issuer: 'seller' },
        loadComponent: () =>
          import('./features/coupons/coupons.page').then((m) => m.CouponsPageComponent),
      },
      {
        path: 'bundles',
        canActivate: [requireShop('COUPONS')],
        title: $localize`โปรโมชันของร้าน`,
        loadComponent: () =>
          import('./features/coupons/bundles.page').then((m) => m.BundlesPageComponent),
      },
      {
        path: 'shipping',
        canActivate: [requireShop()],
        title: $localize`การจัดส่ง`,
        loadComponent: () =>
          import('./features/seller/shipping-settings.page').then(
            (m) => m.ShippingSettingsPageComponent,
          ),
      },
      {
        path: 'shop',
        canActivate: [requireShop()],
        title: $localize`ข้อมูลร้าน`,
        loadComponent: () =>
          import('./features/seller/shop-settings.page').then((m) => m.ShopSettingsPageComponent),
      },
      {
        path: 'front',
        canActivate: [requireShop()],
        title: $localize`ตกแต่งหน้าร้าน`,
        loadComponent: () =>
          import('./features/seller/shop-front.page').then((m) => m.ShopFrontPageComponent),
      },
      {
        path: 'staff',
        title: $localize`พนักงานร้าน`,
        canActivate: [requireShop()],
        loadComponent: () =>
          import('./features/seller/shop-staff.page').then((m) => m.ShopStaffPageComponent),
      },
      {
        path: 'products/new',
        canActivate: [requireShop('PRODUCTS')],
        title: $localize`เพิ่มสินค้า`,
        loadComponent: () =>
          import('./features/seller/product-editor.page').then((m) => m.ProductEditorPageComponent),
      },
      {
        path: 'products/csv',
        canActivate: [requireShop('PRODUCTS')],
        title: $localize`เพิ่มและแก้ไขสินค้าด้วยไฟล์`,
        loadComponent: () =>
          import('./features/seller/product-csv.page').then((m) => m.ProductCsvPageComponent),
      },
      {
        path: 'products/table',
        canActivate: [requireShop('PRODUCTS')],
        title: $localize`แก้ราคาและสต็อกในตาราง`,
        loadComponent: () =>
          import('./features/seller/product-table.page').then((m) => m.ProductTablePageComponent),
      },
      {
        path: 'products/:id',
        canActivate: [requireShop('PRODUCTS')],
        title: $localize`แก้ไขสินค้า`,
        loadComponent: () =>
          import('./features/seller/product-editor.page').then((m) => m.ProductEditorPageComponent),
      },
      {
        path: 'products/:id/stock',
        canActivate: [requireShop('PRODUCTS')],
        title: $localize`สต็อกสินค้า`,
        loadComponent: () =>
          import('./features/seller/product-stock.page').then((m) => m.ProductStockPageComponent),
      },
    ],
  },
  {
    path: 'admin',
    title: $localize`จัดการแพลตฟอร์ม`,
    canActivate: [requireRole('ADMIN')],
    loadComponent: () =>
      import('./features/admin/admin-dashboard.page').then((m) => m.AdminDashboardPageComponent),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'overview' },
      {
        path: 'overview',
        title: $localize`ภาพรวมแพลตฟอร์ม`,
        loadComponent: () =>
          import('./features/admin/admin-overview.page').then((m) => m.AdminOverviewPageComponent),
      },
      {
        path: 'seller-applications',
        title: $localize`ใบสมัครร้านค้า`,
        loadComponent: () =>
          import('./features/admin/admin-applications.page').then(
            (m) => m.AdminApplicationsPageComponent,
          ),
      },
      {
        path: 'users',
        title: $localize`ผู้ใช้`,
        loadComponent: () =>
          import('./features/admin/admin-users.page').then((m) => m.AdminUsersPageComponent),
      },
      {
        path: 'products',
        title: $localize`สินค้า`,
        loadComponent: () =>
          import('./features/admin/admin-products.page').then((m) => m.AdminProductsPageComponent),
      },
      {
        path: 'categories',
        title: $localize`หมวดหมู่สินค้า`,
        loadComponent: () =>
          import('./features/admin/admin-categories.page').then(
            (m) => m.AdminCategoriesPageComponent,
          ),
      },
      {
        path: 'banners',
        title: $localize`แบนเนอร์หน้าแรก`,
        loadComponent: () =>
          import('./features/admin/admin-banners.page').then((m) => m.AdminBannersPageComponent),
      },
      {
        path: 'search',
        title: $localize`คำค้นหา`,
        loadComponent: () =>
          import('./features/admin/admin-search.page').then((m) => m.AdminSearchPageComponent),
      },
      {
        path: 'orders',
        title: $localize`คำสั่งซื้อทั้งหมด`,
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
        title: $localize`คำขอคืนสินค้า`,
        loadComponent: () =>
          import('./features/admin/admin-returns.page').then((m) => m.AdminReturnsPageComponent),
      },
      {
        path: 'content-reports',
        title: $localize`เนื้อหาที่ถูกรายงาน`,
        loadComponent: () =>
          import('./features/admin/admin-content-reports.page').then(
            (m) => m.AdminContentReportsPageComponent,
          ),
      },
      {
        path: 'chat-reports',
        title: $localize`แชตที่ถูกรายงาน`,
        loadComponent: () =>
          import('./features/admin/admin-chat-reports.page').then(
            (m) => m.AdminChatReportsPageComponent,
          ),
      },
      {
        path: 'actions',
        title: $localize`ประวัติการทำงานของผู้ดูแล`,
        loadComponent: () =>
          import('./features/admin/admin-actions.page').then((m) => m.AdminActionsPageComponent),
      },
      {
        path: 'books',
        title: $localize`ตรวจยอดเงินและสต็อก`,
        loadComponent: () =>
          import('./features/admin/admin-books.page').then((m) => m.AdminBooksPageComponent),
      },
      {
        path: 'dead-letters',
        title: $localize`เหตุการณ์ที่ล้มเหลว`,
        loadComponent: () =>
          import('./features/admin/admin-dead-letters.page').then(
            (m) => m.AdminDeadLettersPageComponent,
          ),
      },
      {
        path: 'coupons',
        title: $localize`คูปองแพลตฟอร์ม`,
        data: { issuer: 'admin' },
        loadComponent: () =>
          import('./features/coupons/coupons.page').then((m) => m.CouponsPageComponent),
      },
    ],
  },
  {
    path: 'unauthorized',
    title: $localize`ไม่มีสิทธิ์เข้าถึง`,
    loadComponent: () =>
      import('./features/auth/unauthorized.page').then((m) => m.UnauthorizedPageComponent),
  },
  {
    path: '**',
    title: $localize`ไม่พบหน้านี้`,
    loadComponent: () =>
      import('./features/storefront/not-found.page').then((m) => m.NotFoundPageComponent),
  },
];
