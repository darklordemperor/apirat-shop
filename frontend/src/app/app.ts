import { Location } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, OnInit } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map, startWith } from 'rxjs';
import { ShopPermission } from './core/auth/auth.models';
import { AuthStore } from './core/auth/auth.store';
import { BrowserApp } from './core/browser-app';
import { BrowserReports } from './core/browser-reports';
import { LANGUAGE, linkTo } from './core/language';
import { NotificationBellComponent } from './shared/ui/notification-bell.component';
import { ShopButtonComponent } from './shared/ui/shop-button.component';
import { ThemeButtonComponent } from './shared/ui/theme-button.component';

/** Outlines on a 24 x 24 grid. */
const ICONS = {
  home: 'M3 11.5 12 4l9 7.5M5.5 9.5V20h13V9.5M10 20v-6h4v6',
  cart: 'M3 4h2.5l2.3 11h10.4l2.3-7.5H6.3M9 19.5h.01M17 19.5h.01',
  orders: 'M6 3.5h12v17l-3-2-3 2-3-2-3 2zM9 8.5h6M9 12.5h6',
  shop: 'M4.5 12v8h15v-8M3 9l2-5h14l2 5a3 3 0 0 1-6 0 3 3 0 0 1-6 0 3 3 0 0 1-6 0zM10 20v-4.5h4V20',
  admin: 'M12 3.5l7.5 3v5c0 4.5-3 7.7-7.5 9-4.5-1.3-7.5-4.5-7.5-9v-5zM9 12l2.2 2.2 4-4.2',
} as const;

interface SellerLink {
  readonly path: string;
  readonly label: string;
  readonly exact: boolean;
  readonly needs: ShopPermission | 'ANY' | 'OWNER';
}

@Component({
  selector: 'app-root',
  imports: [
    NotificationBellComponent,
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    ShopButtonComponent,
    ThemeButtonComponent,
  ],
  templateUrl: './app.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App implements OnInit {
  readonly auth = inject(AuthStore);
  private readonly router = inject(Router);
  private readonly browserApp = inject(BrowserApp);
  private readonly browserReports = inject(BrowserReports);

  private readonly currentUrl = toSignal(
    this.router.events.pipe(
      filter((event): event is NavigationEnd => event instanceof NavigationEnd),
      map((event) => event.urlAfterRedirects),
      // The router says "/" until it has opened the first page
      startWith(inject(Location).path() || '/'),
    ),
    { initialValue: '/' },
  );

  /** The same page in the other language, which is another build of the site: a link of the browser, not the router. */
  readonly otherLanguage = LANGUAGE === 'th' ? 'en' : 'th';
  readonly otherLanguageUrl = computed(() => linkTo(this.otherLanguage, this.currentUrl()));

  // Desktop uses top header for customers, sidebar for seller and admin per Handoff spec
  readonly isWorkspaceSidebarMode = computed(() => {
    const url = this.currentUrl();
    return /^\/(seller|admin)([/?#]|$)/.test(url);
  });

  readonly workspaceTitle = computed(() =>
    this.currentUrl().startsWith('/admin') ? 'Admin Console' : 'Seller Center',
  );

  readonly isSellerWorkspace = computed(() => /^\/seller([/?#]|$)/.test(this.currentUrl()));
  private static readonly SELLER_LINKS: readonly SellerLink[] = [
    { path: '/seller', label: $localize`ภาพรวมร้านค้า`, exact: true, needs: 'ANY' },
    { path: '/seller/orders', label: $localize`คำสั่งซื้อของร้าน`, exact: false, needs: 'ORDERS' },
    { path: '/seller/messages', label: $localize`แชต`, exact: false, needs: 'CHAT' },
    { path: '/seller/reviews', label: $localize`รีวิว`, exact: false, needs: 'CHAT' },
    { path: '/seller/questions', label: $localize`คำถาม`, exact: false, needs: 'CHAT' },
    { path: '/seller/earnings', label: $localize`รายได้`, exact: false, needs: 'OWNER' },
    {
      path: '/seller/tax-invoices',
      label: $localize`ใบกำกับภาษี`,
      exact: false,
      needs: 'OWNER',
    },
    { path: '/seller/coupons', label: $localize`คูปองของร้าน`, exact: false, needs: 'COUPONS' },
    { path: '/seller/bundles', label: $localize`โปรโมชัน`, exact: false, needs: 'COUPONS' },
    { path: '/seller/shipping', label: $localize`การจัดส่ง`, exact: false, needs: 'OWNER' },
    { path: '/seller/staff', label: $localize`พนักงาน`, exact: false, needs: 'OWNER' },
    { path: '/seller/front', label: $localize`ตกแต่งหน้าร้าน`, exact: false, needs: 'OWNER' },
    { path: '/seller/shop', label: $localize`ข้อมูลร้าน`, exact: false, needs: 'OWNER' },
  ];
  /** Only what this user may open. */
  readonly sellerLinks = computed(() =>
    App.SELLER_LINKS.filter(
      ({ needs }) =>
        this.auth.isSeller() || needs === 'ANY' || (needs !== 'OWNER' && this.auth.can(needs)),
    ),
  );

  /** Only pages this user may open. Visitors see the customer pages, which ask them to sign in. */
  readonly mobileLinks = computed(() => {
    const shopper = this.auth.isCustomer() || !this.auth.isAuthenticated();
    return [
      { path: '/', label: $localize`หน้าแรก`, icon: ICONS.home },
      ...(shopper
        ? [
            { path: '/cart', label: $localize`ตะกร้า`, icon: ICONS.cart },
            { path: '/orders', label: $localize`คำสั่งซื้อ`, icon: ICONS.orders },
          ]
        : []),
      ...(this.auth.worksForShop()
        ? [
            {
              path: '/seller',
              label: this.auth.isSeller() ? $localize`ร้านของฉัน` : $localize`งานในร้าน`,
              icon: ICONS.shop,
            },
          ]
        : shopper
          ? [{ path: '/sell', label: $localize`เปิดร้าน`, icon: ICONS.shop }]
          : []),
      ...(this.auth.isAdmin()
        ? [{ path: '/admin', label: $localize`แอดมิน`, icon: ICONS.admin }]
        : []),
    ];
  });

  ngOnInit(): void {
    void this.auth.ensureLoaded();
    this.browserApp.start();
    void this.browserReports.start();
  }
}
