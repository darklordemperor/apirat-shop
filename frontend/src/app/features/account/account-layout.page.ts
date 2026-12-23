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
    { path: '/membership', label: 'สมาชิก' },
    { path: '/wallet', label: 'กระเป๋าเงิน' },
    { path: '/wishlist', label: 'รายการโปรด' },
    { path: '/messages', label: 'แชต' },
    { path: '/addresses', label: 'ที่อยู่จัดส่ง' },
    { path: '/security', label: 'ความปลอดภัย' },
  ];
}
