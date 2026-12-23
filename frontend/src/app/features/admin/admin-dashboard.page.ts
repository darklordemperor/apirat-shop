import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TwoStepHintComponent } from '../account/two-step-hint.component';

@Component({
  selector: 'app-admin-dashboard-page',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, TwoStepHintComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-5">
      <h1 class="text-xl font-bold text-ink-primary">จัดการแพลตฟอร์ม</h1>
      <nav
        aria-label="เมนูผู้ดูแลระบบ"
        class="flex gap-5 scroll-row border-b border-border-subtle text-sm whitespace-nowrap"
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
    { path: '/admin/seller-applications', label: 'ใบสมัครร้านค้า' },
    { path: '/admin/mall', label: 'Apirat Mall' },
    { path: '/admin/users', label: 'ผู้ใช้' },
    { path: '/admin/products', label: 'สินค้า' },
    { path: '/admin/categories', label: 'หมวดหมู่' },
    { path: '/admin/orders', label: 'คำสั่งซื้อ' },
    { path: '/admin/returns', label: 'คำขอคืนสินค้า' },
    { path: '/admin/coupons', label: 'คูปอง' },
    { path: '/admin/actions', label: 'ประวัติการจัดการ' },
    { path: '/admin/dead-letters', label: 'เหตุการณ์ล้มเหลว' },
  ];
}
