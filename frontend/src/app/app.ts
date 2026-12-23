import { ChangeDetectionStrategy, Component, computed, inject, OnInit } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map, startWith } from 'rxjs';
import { AuthStore } from './core/auth/auth.store';
import { NotificationBellComponent } from './shared/ui/notification-bell.component';
import { ShopButtonComponent } from './shared/ui/shop-button.component';

/** Outlines on a 24 x 24 grid. */
const ICONS = {
  home: 'M3 11.5 12 4l9 7.5M5.5 9.5V20h13V9.5M10 20v-6h4v6',
  cart: 'M3 4h2.5l2.3 11h10.4l2.3-7.5H6.3M9 19.5h.01M17 19.5h.01',
  orders: 'M6 3.5h12v17l-3-2-3 2-3-2-3 2zM9 8.5h6M9 12.5h6',
  shop: 'M4.5 12v8h15v-8M3 9l2-5h14l2 5a3 3 0 0 1-6 0 3 3 0 0 1-6 0 3 3 0 0 1-6 0zM10 20v-4.5h4V20',
  admin: 'M12 3.5l7.5 3v5c0 4.5-3 7.7-7.5 9-4.5-1.3-7.5-4.5-7.5-9v-5zM9 12l2.2 2.2 4-4.2',
} as const;

@Component({
  selector: 'app-root',
  imports: [
    NotificationBellComponent,
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    ShopButtonComponent,
  ],
  templateUrl: './app.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App implements OnInit {
  readonly auth = inject(AuthStore);
  private readonly router = inject(Router);

  private readonly currentUrl = toSignal(
    this.router.events.pipe(
      filter((event): event is NavigationEnd => event instanceof NavigationEnd),
      map((event) => event.urlAfterRedirects),
      startWith(this.router.url),
    ),
    { initialValue: '/' },
  );

  // Desktop uses top header for customers, sidebar for seller and admin per Handoff spec
  readonly isWorkspaceSidebarMode = computed(() => {
    const url = this.currentUrl();
    return /^\/(seller|admin)([/?#]|$)/.test(url);
  });

  readonly workspaceTitle = computed(() =>
    this.currentUrl().startsWith('/admin') ? 'Admin Console' : 'Seller Center',
  );

  readonly isSellerWorkspace = computed(() => /^\/seller([/?#]|$)/.test(this.currentUrl()));
  readonly sellerLinks = [
    { path: '/seller', label: 'ภาพรวมร้านค้า', exact: true },
    { path: '/seller/orders', label: 'คำสั่งซื้อของร้าน', exact: false },
    { path: '/seller/messages', label: 'แชต', exact: false },
    { path: '/seller/reviews', label: 'รีวิว', exact: false },
    { path: '/seller/earnings', label: 'รายได้', exact: false },
    { path: '/seller/coupons', label: 'คูปองของร้าน', exact: false },
    { path: '/seller/shop', label: 'ข้อมูลร้าน', exact: false },
  ] as const;

  /** Only pages this user may open. Visitors see the customer pages, which ask them to sign in. */
  readonly mobileLinks = computed(() => {
    const shopper = this.auth.isCustomer() || !this.auth.isAuthenticated();
    return [
      { path: '/', label: 'หน้าแรก', icon: ICONS.home },
      ...(shopper
        ? [
            { path: '/cart', label: 'ตะกร้า', icon: ICONS.cart },
            { path: '/orders', label: 'คำสั่งซื้อ', icon: ICONS.orders },
          ]
        : []),
      ...(this.auth.isSeller()
        ? [{ path: '/seller', label: 'ร้านของฉัน', icon: ICONS.shop }]
        : shopper
          ? [{ path: '/sell', label: 'เปิดร้าน', icon: ICONS.shop }]
          : []),
      ...(this.auth.isAdmin() ? [{ path: '/admin', label: 'แอดมิน', icon: ICONS.admin }] : []),
    ];
  });

  ngOnInit(): void {
    void this.auth.ensureLoaded();
  }
}
