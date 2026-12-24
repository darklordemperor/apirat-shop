import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Authenticator } from '../../core/api/api.models';

/** Reminds sellers and admins to protect their login. Says nothing once they did, or when nobody knows. */
@Component({
  selector: 'app-two-step-hint',
  host: { class: 'block empty:hidden' },
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (passwordIsEnough()) {
      <p i18n class="panel text-sm" data-testid="two-step-hint">
        บัญชีนี้เข้าสู่ระบบด้วยรหัสผ่านอย่างเดียว
        <a routerLink="/security" class="font-semibold text-brand-primary hover:underline"
          >เปิดการยืนยันสองขั้น →</a
        >
      </p>
    }
  `,
})
export class TwoStepHintComponent {
  readonly authenticators = httpResource<readonly Authenticator[]>(
    () => '/api/v1/users/me/authenticators',
  );
  readonly passwordIsEnough = computed(
    () =>
      this.authenticators.hasValue() && this.authenticators.value().every((item) => item.passkey),
  );
}
