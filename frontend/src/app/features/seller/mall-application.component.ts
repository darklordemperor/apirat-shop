import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MallApplication } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

/** Status of the shop in Apirat Mall, and the form to apply. */
@Component({
  selector: 'app-mall-application',
  imports: [MallBadgeComponent, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <section class="panel space-y-2 text-sm" data-testid="mall-application">
      <h2 class="text-base font-bold">Apirat Mall</h2>
      @if (application.error()) {
        <p class="text-brand-pink" role="alert">{{ message(application.error()) }}</p>
      } @else if (application.hasValue()) {
        @switch (application.value()?.status) {
          @case ('PENDING') {
            <p role="status">ส่งใบสมัครแล้ว รอผู้ดูแลระบบตรวจสอบ</p>
          }
          @case ('APPROVED') {
            <p role="status">
              <app-mall-badge /> ร้านของคุณอยู่ใน Apirat Mall ลูกค้าใช้คูปอง Mall กับสินค้าของร้านได้
            </p>
          }
          @case ('REJECTED') {
            <p class="text-brand-pink">ใบสมัครถูกปฏิเสธ: {{ application.value()?.decisionReason }}</p>
          }
          @case ('REVOKED') {
            <p class="text-brand-pink">
              ร้านถูกถอนออกจาก Apirat Mall: {{ application.value()?.decisionReason }}
            </p>
          }
          @default {
            <p class="text-ink-muted">ร้านใน Apirat Mall จะได้ป้าย Mall และลูกค้าใช้คูปอง Mall ได้</p>
          }
        }
        @if (canApply()) {
          <form class="space-y-2" (submit)="$event.preventDefault(); apply(statement.value)">
            <label class="block font-medium">
              ทำไมร้านของคุณควรอยู่ใน Apirat Mall
              <textarea
                #statement
                class="field-input mt-1"
                rows="3"
                required
                maxlength="1000"
              ></textarea>
            </label>
            <app-shop-button type="submit" variant="secondary" [disabled]="busy()">
              สมัครเข้า Apirat Mall
            </app-shop-button>
          </form>
        }
        @if (error()) {
          <p class="text-brand-pink" role="alert">{{ error() }}</p>
        }
      } @else {
        <p class="text-ink-muted" role="status">กำลังโหลด…</p>
      }
    </section>
  `,
})
export class MallApplicationComponent {
  private readonly api = inject(ShopApi);

  /** Null when the shop never applied. */
  readonly application = httpResource<MallApplication | null>(
    () => '/api/v1/seller/shop/mall-application',
  );
  readonly canApply = computed(() => {
    if (!this.application.hasValue()) {
      return false;
    }
    const status = this.application.value()?.status;
    return status !== 'PENDING' && status !== 'APPROVED';
  });
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;

  async apply(statement: string): Promise<void> {
    if (!statement.trim()) {
      this.error.set('กรุณากรอกเหตุผล');
      return;
    }
    this.busy.set(true);
    this.error.set('');
    try {
      this.application.set(await this.api.applyToMall(statement));
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
