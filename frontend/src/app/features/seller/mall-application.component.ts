import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MallApplication } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

/** Status of the shop in Apirat Mall, and the form to apply. */
@Component({
  selector: 'app-mall-application',
  imports: [MallBadgeComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <section class="panel space-y-2 text-sm" data-testid="mall-application">
      <h2 class="text-base font-bold">Apirat Mall</h2>
      @if (application.error()) {
        <p class="text-danger" role="alert">{{ message(application.error()) }}</p>
      } @else if (application.hasValue()) {
        @switch (application.value()?.status) {
          @case ('PENDING') {
            <p i18n role="status">ส่งใบสมัครแล้ว รอผู้ดูแลระบบตรวจสอบ</p>
          }
          @case ('APPROVED') {
            <p role="status">
              <app-mall-badge />
              <ng-container i18n
                >ร้านของคุณอยู่ใน Apirat Mall ลูกค้าใช้คูปอง Mall กับสินค้าของร้านได้</ng-container
              >
            </p>
          }
          @case ('REJECTED') {
            <p i18n class="text-danger">ใบสมัครถูกปฏิเสธ: {{ application.value()?.decisionReason }}</p>
          }
          @case ('REVOKED') {
            <p i18n class="text-danger">
              ร้านถูกถอนออกจาก Apirat Mall: {{ application.value()?.decisionReason }}
            </p>
          }
          @default {
            <p i18n class="text-ink-muted">ร้านใน Apirat Mall จะได้ป้าย Mall และลูกค้าใช้คูปอง Mall ได้</p>
          }
        }
        @if (canApply()) {
          <form class="space-y-2" (submit)="$event.preventDefault(); apply(statement.value)">
            <label class="block font-medium">
              <ng-container i18n>ทำไมร้านของคุณควรอยู่ใน Apirat Mall </ng-container>
              <textarea
                #statement
                class="field-input mt-1"
                rows="3"
                required
                maxlength="1000"
              ></textarea>
            </label>
            <app-shop-button i18n type="submit" variant="secondary" [disabled]="busy()">
              สมัครเข้า Apirat Mall
            </app-shop-button>
          </form>
        }
        @if (error()) {
          <p class="text-danger" role="alert">{{ error() }}</p>
        }
      } @else {
        <app-skeleton shape="lines" [count]="2" />
      }
    </section>
  `,
})
export class MallApplicationComponent {
  private readonly api = inject(SellerApi);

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
      this.error.set($localize`กรุณากรอกเหตุผล`);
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
