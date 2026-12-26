import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

/** The tabs above everything that belongs to the account of a customer. */
@Component({
  selector: 'app-account-layout-page',
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <nav
      aria-label="เมนูบัญชี"
      i18n-aria-label
      class="mb-5 flex gap-5 scroll-row border-b border-border-subtle text-sm whitespace-nowrap"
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
    <router-outlet />
  `,
})
export class AccountLayoutPageComponent {
  readonly tabs = [
    { path: '/membership', label: $localize`สมาชิก` },
    { path: '/points', label: $localize`แต้มสะสม` },
    { path: '/coupons', label: $localize`คูปองของฉัน` },
    { path: '/wallet', label: $localize`กระเป๋าเงิน` },
    { path: '/wishlist', label: $localize`รายการโปรด` },
    { path: '/following', label: $localize`ร้านที่ติดตาม` },
    { path: '/messages', label: $localize`แชต` },
    { path: '/addresses', label: $localize`ที่อยู่จัดส่ง` },
    { path: '/security', label: $localize`ความปลอดภัย` },
  ];
}
