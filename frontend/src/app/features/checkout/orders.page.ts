import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Order, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { OrderCardComponent } from './order-card.component';

@Component({
  selector: 'app-orders-page',
  imports: [OrderCardComponent, RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-2xl space-y-4">
      <h1 class="text-xl font-bold text-ink-primary">คำสั่งซื้อของฉัน</h1>
      @if (orders.error()) {
        <p class="panel text-sm text-brand-pink" role="alert">{{ message(orders.error()) }}</p>
      } @else if (orders.hasValue()) {
        @for (order of orders.value().items; track order.id) {
          <div>
            <app-order-card [order]="order" />
            @if (order.status === 'PENDING_STOCK' || order.status === 'PENDING_PAYMENT') {
              <a
                [routerLink]="['/checkout', order.checkoutId]"
                class="mt-1 inline-block text-sm font-semibold text-brand-violet hover:underline"
              >
                ไปชำระเงิน →
              </a>
            }
          </div>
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
  readonly page = signal(0);
  readonly orders = httpResource<Page<Order>>(() => ({
    url: '/api/v1/orders',
    params: { page: this.page() },
  }));
  readonly message = problemMessage;
}
