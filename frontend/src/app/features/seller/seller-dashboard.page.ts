import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { AuthStore } from '../../core/auth/auth.store';

@Component({
  selector: 'app-seller-dashboard-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <div class="rounded-2xl border border-border-subtle bg-surface-card p-6">
        <span
          class="inline-block rounded-full bg-surface-canvas px-3 py-1 text-xs font-semibold text-brand-violet"
        >
          SELLER WORKSPACE
        </span>
        <h1 class="mt-2 text-xl font-bold text-ink-primary">Seller Center</h1>
        <p class="mt-1 text-sm text-ink-muted">
          ยินดีต้อนรับ {{ auth.currentUser()?.displayName ?? 'Seller' }} — พื้นที่จัดการสินค้า, ตัวเลือกสินค้า (Variants),
          สต็อก และคูปองร้านค้า (Phase 2–5)
        </p>
      </div>
    </section>
  `,
})
export class SellerDashboardPageComponent {
  readonly auth = inject(AuthStore);
}
