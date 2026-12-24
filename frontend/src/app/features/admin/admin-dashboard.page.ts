import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TwoStepHintComponent } from '../account/two-step-hint.component';

@Component({
  selector: 'app-admin-dashboard-page',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, TwoStepHintComponent],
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
      <app-two-step-hint />
      <router-outlet />
    </section>
  `,
})
export class AdminDashboardPageComponent {
  readonly tabs = [
    { path: '/admin/seller-applications', label: $localize`ใบสมัครร้านค้า` },
    { path: '/admin/mall', label: 'Apirat Mall' },
    { path: '/admin/users', label: $localize`ผู้ใช้` },
    { path: '/admin/products', label: $localize`สินค้า` },
    { path: '/admin/categories', label: $localize`หมวดหมู่` },
    { path: '/admin/orders', label: $localize`คำสั่งซื้อ` },
    { path: '/admin/returns', label: $localize`คำขอคืนสินค้า` },
    { path: '/admin/content-reports', label: $localize`เนื้อหาที่ถูกรายงาน` },
    { path: '/admin/chat-reports', label: $localize`แชตที่ถูกรายงาน` },
    { path: '/admin/coupons', label: $localize`คูปอง` },
    { path: '/admin/actions', label: $localize`ประวัติการจัดการ` },
    { path: '/admin/books', label: $localize`ตรวจยอด` },
    { path: '/admin/dead-letters', label: $localize`เหตุการณ์ล้มเหลว` },
  ];
}
