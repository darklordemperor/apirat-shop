import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Order, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { AdminApi } from '../../core/api/admin-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { OrderCardComponent } from '../checkout/order-card.component';
import { ReasonFormComponent } from './reason-form.component';

/** Returns that the customer and the seller do not agree about, longest waiting first. */
@Component({
  selector: 'app-admin-returns-page',
  imports: [OrderCardComponent, ReasonFormComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="space-y-3">
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }
      @if (orders.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(orders.error()) }}</p>
      } @else if (orders.hasValue()) {
        @for (order of orders.value().items; track order.id) {
          <app-order-card [order]="order">
            @if (deciding()?.id === order.id) {
              <app-reason-form
                class="mt-3"
                [warning]="deciding()?.refund ? refundWarning : rejectWarning"
                [confirmLabel]="deciding()?.refund ? refundLabel : rejectLabel"
                [busy]="busy()"
                (confirmed)="decide(order, $event)"
                (cancelled)="deciding.set(null)"
              />
            } @else {
              <div class="mt-3 flex flex-wrap gap-2">
                <app-shop-button i18n (pressed)="deciding.set({ id: order.id, refund: true })">
                  ให้คืนเงินลูกค้า
                </app-shop-button>
                <app-shop-button
                  i18n
                  variant="secondary"
                  (pressed)="deciding.set({ id: order.id, refund: false })"
                >
                  ไม่ให้คืน จ่ายเงินร้าน
                </app-shop-button>
              </div>
            }
          </app-order-card>
        } @empty {
          <p i18n class="panel text-center text-sm text-ink-muted">ไม่มีคำขอคืนสินค้าที่รอตัดสิน</p>
        }
        @if (orders.value().totalPages > 1 || page() > 0) {
          <div class="flex items-center justify-center gap-3 text-sm">
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() === 0"
              (pressed)="page.set(page() - 1)"
            >
              ก่อนหน้า
            </app-shop-button>
            <span>{{ page() + 1 }} / {{ orders.value().totalPages }}</span>
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() + 1 >= orders.value().totalPages"
              (pressed)="page.set(page() + 1)"
            >
              ถัดไป
            </app-shop-button>
          </div>
        }
      } @else {
        <app-skeleton shape="orders" [count]="3" />
      }
    </div>
  `,
})
export class AdminReturnsPageComponent {
  private readonly api = inject(AdminApi);

  readonly page = signal(0);
  readonly orders = httpResource<Page<Order>>(() => ({
    url: '/api/v1/admin/returns',
    params: { page: this.page() },
  }));
  readonly deciding = signal<{ readonly id: string; readonly refund: boolean } | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly refundWarning = $localize`ลูกค้าได้เงินคืนเต็มจำนวน และร้านไม่ได้รายได้จากคำสั่งซื้อนี้ ทั้งสองฝ่ายจะเห็นเหตุผล`;
  readonly refundLabel = $localize`คืนเงินลูกค้า`;
  readonly rejectLabel = $localize`ไม่ให้คืน`;
  readonly rejectWarning = $localize`คำสั่งซื้อจะสำเร็จและเงินเข้าร้าน ลูกค้าขอคืนอีกไม่ได้ ทั้งสองฝ่ายจะเห็นเหตุผล`;

  async decide(order: Order, reason: string): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await this.api.decideReturn(order.id, this.deciding()?.refund === true, reason);
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      this.deciding.set(null);
      this.orders.reload();
    }
  }
}
