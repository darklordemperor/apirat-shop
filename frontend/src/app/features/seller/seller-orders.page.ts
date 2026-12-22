import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { OrderStatus, Page, SellerOrder } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { OrderCardComponent } from '../checkout/order-card.component';

@Component({
  selector: 'app-seller-orders-page',
  imports: [OrderCardComponent, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <h1 class="text-xl font-bold text-ink-primary">คำสั่งซื้อของร้าน</h1>
      <select
        aria-label="สถานะคำสั่งซื้อ"
        class="field-input sm:w-56"
        (change)="filter($any($event.target).value)"
      >
        @for (option of statuses; track option.value) {
          <option [value]="option.value">{{ option.label }}</option>
        }
      </select>
      @if (error()) {
        <p class="text-sm text-brand-pink" role="alert">{{ error() }}</p>
      }
      @if (orders.error()) {
        <p class="panel text-sm text-brand-pink" role="alert">{{ message(orders.error()) }}</p>
      } @else if (orders.hasValue()) {
        @for (row of orders.value().items; track row.order.id) {
          <app-order-card [order]="row.order">
            @if (row.shipTo; as shipTo) {
              <div class="mt-3 border-t border-border-subtle pt-3">
                <p class="font-semibold">จัดส่งถึง {{ shipTo.recipientName }} · {{ shipTo.phone }}</p>
                <p class="whitespace-pre-line text-ink-muted">{{ shipTo.address }}</p>
              </div>
            }
            @if (row.order.status === 'PAID') {
              <div class="mt-3 flex flex-wrap items-center gap-3">
                <app-shop-button [disabled]="busy()" (pressed)="ship(row)">
                  ยืนยันว่าจัดส่งแล้ว
                </app-shop-button>
                <p class="text-xs text-brand-pink">
                  ถ้าไม่จัดส่งภายใน {{ date(row.deadline) }} ระบบจะยกเลิกและคืนเงินลูกค้า
                </p>
              </div>
            } @else if (row.order.status === 'SHIPPED') {
              <p class="mt-2 text-xs text-ink-muted">
                ถ้าลูกค้าไม่ยืนยัน ระบบจะปิดคำสั่งซื้อเป็นสำเร็จเมื่อ {{ date(row.deadline) }}
              </p>
            }
          </app-order-card>
        } @empty {
          <p class="panel text-center text-sm text-ink-muted">ไม่มีคำสั่งซื้อในสถานะนี้</p>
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
export class SellerOrdersPageComponent {
  private readonly api = inject(ShopApi);

  readonly statuses: readonly { value: OrderStatus | ''; label: string }[] = [
    { value: 'PAID', label: 'ต้องจัดส่ง' },
    { value: 'SHIPPED', label: 'กำลังจัดส่ง' },
    { value: 'COMPLETED', label: 'สำเร็จ' },
    { value: 'CANCELLED', label: 'ยกเลิก' },
    { value: '', label: 'ทั้งหมด' },
  ];
  readonly status = signal<OrderStatus | ''>('PAID');
  readonly page = signal(0);
  readonly orders = httpResource<Page<SellerOrder>>(() => {
    const status = this.status();
    return {
      url: '/api/v1/seller/orders',
      params: { page: this.page(), ...(status && { status }) },
    };
  });
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;

  filter(status: OrderStatus | ''): void {
    this.page.set(0);
    this.status.set(status);
  }

  date(value: string | null): string {
    return value
      ? new Date(value).toLocaleString('th-TH', { dateStyle: 'medium', timeStyle: 'short' })
      : '';
  }

  async ship(row: SellerOrder): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await this.api.shipOrder(row.order.id);
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      this.orders.reload();
    }
  }
}
