import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { AuthStore } from '../../core/auth/auth.store';

@Component({
  selector: 'app-admin-dashboard-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <div class="rounded-2xl border border-border-subtle bg-surface-card p-6">
        <span
          class="inline-block rounded-full bg-surface-canvas px-3 py-1 text-xs font-semibold text-brand-pink"
        >
          ADMIN CONSOLE
        </span>
        <h1 class="mt-2 text-xl font-bold text-ink-primary">Platform Administration</h1>
        <p class="mt-1 text-sm text-ink-muted">
          ยินดีต้อนรับ {{ auth.currentUser()?.displayName ?? 'Admin' }} — พื้นที่อนุมัติร้านค้า, ระงับผู้ใช้/สินค้า,
          จัดการคูปองแพลตฟอร์ม และอนุมัติ Apirat Mall (Phase 2–7)
        </p>
      </div>
    </section>
  `,
})
export class AdminDashboardPageComponent {
  readonly auth = inject(AuthStore);
}
