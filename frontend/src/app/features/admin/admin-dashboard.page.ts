import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Authenticator } from '../../core/api/api.models';
import { AuthStore } from '../../core/auth/auth.store';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { every } from '../chat/every';

/** The gateway refuses admins without an authenticator app, and changes long after the login. This page says so first. */
@Component({
  selector: 'app-admin-dashboard-page',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-5">
      <h1 i18n class="text-xl font-bold text-ink-primary">จัดการแพลตฟอร์ม</h1>
      <nav
        aria-label="เมนูผู้ดูแลระบบ"
        i18n-aria-label
        class="flex gap-5 scroll-row border-b border-border-subtle text-sm whitespace-nowrap md:flex-wrap md:gap-y-2"
      >
        @for (tab of tabs; track tab.path) {
          <a
            [routerLink]="tab.path"
            routerLinkActive="font-semibold"
            ariaCurrentWhenActive="page"
            class="border-b-2 border-transparent pb-2 text-ink-muted aria-[current=page]:border-brand-primary aria-[current=page]:text-brand-primary"
          >
            {{ tab.label }}
          </a>
        }
      </nav>
      @if (authenticators.isLoading()) {
        <app-skeleton shape="rows" [count]="4" />
      } @else if (passwordIsEnough()) {
        <div class="panel max-w-xl space-y-3 text-sm" data-testid="second-factor-required">
          <h2 i18n class="font-bold">เปิดการยืนยันสองขั้นก่อน</h2>
          <p i18n>
            ผู้ดูแลระบบเห็นข้อมูลของทุกคน จึงต้องเข้าสู่ระบบด้วยรหัสผ่านและรหัสจากแอปยืนยันตัวตน
            เพิ่มแอปครั้งเดียวแล้วกลับมาที่หน้านี้ได้เลย
          </p>
          <a
            i18n
            routerLink="/security"
            class="inline-block rounded-xl bg-brand-fill px-4 py-2 font-semibold text-white"
            >ไปเพิ่มแอปยืนยันตัวตน</a
          >
        </div>
      } @else {
        @if (loginTooOld()) {
          <div
            class="panel flex flex-wrap items-center justify-between gap-3 text-sm"
            role="status"
            data-testid="login-too-old"
          >
            <p i18n class="min-w-0 flex-1 basis-60">
              เข้าสู่ระบบมาเกิน 30 นาทีแล้ว ยังดูข้อมูลได้ แต่ต้องยืนยันตัวตนอีกครั้งก่อนอนุมัติหรือแก้ไข
            </p>
            <app-shop-button i18n (pressed)="confirm()">ยืนยันตัวตน</app-shop-button>
          </div>
        }
        <router-outlet />
      }
    </section>
  `,
})
export class AdminDashboardPageComponent {
  private readonly auth = inject(AuthStore);
  private readonly router = inject(Router);

  readonly tabs = [
    { path: '/admin/overview', label: $localize`ภาพรวม` },
    { path: '/admin/seller-applications', label: $localize`ใบสมัครร้านค้า` },
    { path: '/admin/mall', label: 'Apirat Mall' },
    { path: '/admin/users', label: $localize`ผู้ใช้` },
    { path: '/admin/products', label: $localize`สินค้า` },
    { path: '/admin/categories', label: $localize`หมวดหมู่` },
    { path: '/admin/banners', label: $localize`แบนเนอร์` },
    { path: '/admin/search', label: $localize`คำค้นหา` },
    { path: '/admin/orders', label: $localize`คำสั่งซื้อ` },
    { path: '/admin/returns', label: $localize`คำขอคืนสินค้า` },
    { path: '/admin/content-reports', label: $localize`เนื้อหาที่ถูกรายงาน` },
    { path: '/admin/chat-reports', label: $localize`แชตที่ถูกรายงาน` },
    { path: '/admin/coupons', label: $localize`คูปอง` },
    { path: '/admin/actions', label: $localize`ประวัติการจัดการ` },
    { path: '/admin/books', label: $localize`ตรวจยอด` },
    { path: '/admin/dead-letters', label: $localize`เหตุการณ์ล้มเหลว` },
  ];

  readonly authenticators = httpResource<readonly Authenticator[]>(
    () => '/api/v1/users/me/authenticators',
  );
  /** A passkey does not count: the password alone still opens the account then. */
  readonly passwordIsEnough = computed(
    () =>
      this.authenticators.hasValue() && this.authenticators.value().every((item) => item.passkey),
  );
  private readonly now = signal(Date.now());
  readonly loginTooOld = computed(() => {
    const until = this.auth.currentUser()?.confirmedUntil;
    return !!until && Date.parse(until) <= this.now();
  });

  constructor() {
    every(15_000, () => this.now.set(Date.now()));
  }

  confirm(): void {
    this.auth.confirmLogin(this.router.url.split(/[?#]/)[0]);
  }
}
