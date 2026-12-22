import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Order, Page, PaymentOutcome } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { OrderCardComponent } from './order-card.component';

const REFUND_POLL_MS = 1500;

@Component({
  selector: 'app-orders-page',
  imports: [OrderCardComponent, RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-2xl space-y-4">
      <h1 class="text-xl font-bold text-ink-primary">คำสั่งซื้อของฉัน</h1>
      @if (error()) {
        <p class="text-sm text-brand-pink" role="alert">{{ error() }}</p>
      }
      @if (orders.error()) {
        <p class="panel text-sm text-brand-pink" role="alert">{{ message(orders.error()) }}</p>
      } @else if (orders.hasValue()) {
        @for (order of orders.value().items; track order.id) {
          <app-order-card [order]="order">
            @switch (order.status) {
              @case ('PENDING_STOCK') {
                <a [routerLink]="['/checkout', order.checkoutId]" [class]="linkClass">
                  ดูการสั่งซื้อ →
                </a>
              }
              @case ('PENDING_PAYMENT') {
                <a [routerLink]="['/checkout', order.checkoutId]" [class]="linkClass">
                  ไปชำระเงิน →
                </a>
              }
              @case ('PAID') {
                @if (cancellingId() === order.id) {
                  <form
                    class="mt-3 flex flex-wrap items-end gap-2 border-t border-border-subtle pt-3"
                    (submit)="$event.preventDefault(); cancel(order, $any(outcome.value))"
                  >
                    <label class="text-xs font-medium">
                      ผลการคืนเงินจำลอง
                      <select #outcome class="field-select mt-1">
                        <option value="SUCCESS">คืนเงินสำเร็จ</option>
                        <option value="FAILURE">ถูกปฏิเสธ</option>
                        <option value="TIMEOUT">ไม่ตอบกลับ</option>
                      </select>
                    </label>
                    <app-shop-button type="submit" [disabled]="busy()"> ยืนยันยกเลิก </app-shop-button>
                    <app-shop-button variant="secondary" (pressed)="cancellingId.set('')">
                      ไม่ยกเลิก
                    </app-shop-button>
                  </form>
                } @else {
                  <button
                    type="button"
                    class="mt-2 font-medium text-brand-pink hover:underline"
                    (click)="cancellingId.set(order.id)"
                  >
                    ยกเลิกและขอคืนเงิน
                  </button>
                }
              }
              @case ('SHIPPED') {
                <div class="mt-3">
                  <app-shop-button [disabled]="busy()" (pressed)="confirmReceived(order)">
                    ได้รับสินค้าแล้ว
                  </app-shop-button>
                </div>
              }
              @case ('CANCELLED') {
                @if (order.refundStatus === 'FAILED' || order.refundStatus === 'PROCESSING') {
                  <div class="mt-3">
                    <app-shop-button
                      variant="secondary"
                      [disabled]="busy()"
                      (pressed)="retryRefund(order)"
                    >
                      ขอคืนเงินอีกครั้ง
                    </app-shop-button>
                  </div>
                }
              }
            }
          </app-order-card>
        } @empty {
          <p class="panel text-center text-sm text-ink-muted">ยังไม่มีคำสั่งซื้อ</p>
        }
        @if (orders.value().totalPages > 1) {
          <div class="flex items-center justify-center gap-3 text-sm">
            <app-shop-button
              variant="secondary"
              [disabled]="page() === 0"
              (pressed)="page.set(page() - 1)"
            >
              ก่อนหน้า
            </app-shop-button>
            <span>{{ page() + 1 }} / {{ orders.value().totalPages }}</span>
            <app-shop-button
              variant="secondary"
              [disabled]="page() + 1 >= orders.value().totalPages"
              (pressed)="page.set(page() + 1)"
            >
              ถัดไป
            </app-shop-button>
          </div>
        }
      } @else {
        <p class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
      }
    </section>
  `,
})
export class OrdersPageComponent {
  private readonly api = inject(ShopApi);

  readonly page = signal(0);
  readonly orders = httpResource<Page<Order>>(() => ({
    url: '/api/v1/orders',
    params: { page: this.page() },
  }));
  readonly cancellingId = signal('');
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly linkClass = 'mt-2 inline-block text-sm font-semibold text-brand-violet hover:underline';
  /** Refunds asked for again here: order-service hears about the result a moment later. */
  private readonly retried = signal<ReadonlySet<string>>(new Set());

  constructor() {
    effect((onCleanup) => {
      if (!this.orders.hasValue() || this.orders.isLoading()) {
        return;
      }
      const waiting = this.orders
        .value()
        .items.some(
          (order) =>
            order.refundStatus === 'PENDING' ||
            (this.retried().has(order.id) && order.refundStatus !== 'SUCCEEDED'),
        );
      if (waiting) {
        const timer = setTimeout(() => this.orders.reload(), REFUND_POLL_MS);
        onCleanup(() => clearTimeout(timer));
      }
    });
  }

  async cancel(order: Order, simulatedRefund: PaymentOutcome): Promise<void> {
    await this.run(() => this.api.cancelOrder(order.id, simulatedRefund));
    this.cancellingId.set('');
  }

  async confirmReceived(order: Order): Promise<void> {
    await this.run(() => this.api.confirmReceived(order.id));
  }

  async retryRefund(order: Order): Promise<void> {
    await this.run(async () => {
      await this.api.retryRefund(order.id, 'SUCCESS', crypto.randomUUID());
      this.retried.update((current) => new Set(current).add(order.id));
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      this.orders.reload();
    }
  }
}
