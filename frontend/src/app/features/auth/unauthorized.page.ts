import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { AuthStore } from '../../core/auth/auth.store';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

const ACCOUNTS: Readonly<Record<string, string>> = {
  CUSTOMER: 'บัญชีลูกค้า',
  SELLER: 'บัญชีผู้ขาย',
  ADMIN: 'บัญชีผู้ดูแลระบบ',
};

@Component({
  selector: 'app-unauthorized-page',
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mx-auto max-w-md rounded-2xl border border-border-subtle bg-surface-card p-6 text-center">
      <h1 class="text-lg font-bold text-ink-primary">ไม่มีสิทธิ์เข้าถึงหน้านี้</h1>
      <p class="mt-2 text-sm text-ink-muted">
        ต้องเข้าสู่ระบบด้วย<span class="font-semibold">{{ requiredAccount() }}</span>
      </p>
      <div class="mt-5 flex items-center justify-center gap-3">
        @if (!auth.isAuthenticated()) {
          <app-shop-button variant="primary" (pressed)="auth.loginWithKeycloak()">
            เข้าสู่ระบบด้วย Keycloak
          </app-shop-button>
        }
        <a routerLink="/" class="text-sm font-medium text-brand-primary hover:underline">
          กลับหน้าแรก
        </a>
      </div>
    </div>
  `,
})
export class UnauthorizedPageComponent {
  readonly auth = inject(AuthStore);
  private readonly route = inject(ActivatedRoute);
  readonly requiredAccount = toSignal(
    this.route.queryParamMap.pipe(map((params) => ACCOUNTS[params.get('required') ?? ''] ?? 'บัญชีของคุณ')),
    { initialValue: 'บัญชีของคุณ' },
  );
}
