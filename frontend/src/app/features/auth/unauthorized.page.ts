import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { AuthStore } from '../../core/auth/auth.store';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

@Component({
  selector: 'app-unauthorized-page',
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mx-auto max-w-md rounded-2xl border border-border-subtle bg-surface-card p-6 text-center">
      <h1 class="text-lg font-bold text-ink-primary">ไม่มีสิทธิ์เข้าถึงหน้านี้</h1>
      <p class="mt-2 text-sm text-ink-muted">
        ต้องเข้าสู่ระบบด้วยบัญชีที่มีสิทธิ์ <span class="font-semibold">{{ requiredRole() }}</span>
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
  readonly requiredRole = toSignal(
    this.route.queryParamMap.pipe(map((params) => params.get('required') ?? 'AUTHENTICATED')),
    { initialValue: 'AUTHENTICATED' },
  );
}
