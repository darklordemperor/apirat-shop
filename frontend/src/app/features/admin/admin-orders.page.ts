import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { OrderDetail, OrderStatus, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { formatPhone, subscriberDigits } from '../../shared/phone-number';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { OrderCardComponent } from '../checkout/order-card.component';
import { orderNumber } from '../checkout/order-number';
import { ORDER_STATUS_LABELS } from '../checkout/order-status';
import { LOCALE } from '../../core/language';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

/** For helping customers and sellers. There is nothing to change here on purpose. */
@Component({
  selector: 'app-admin-orders-page',
  imports: [OrderCardComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form
      class="mb-3 flex flex-wrap gap-2"
      role="search"
      (submit)="$event.preventDefault(); search(text.value)"
    >
      <input
        #text
        type="search"
        class="field-input min-w-0 flex-1"
        maxlength="40"
        [value]="query()"
        aria-label="เลขที่คำสั่งซื้อ หรือเบอร์โทรผู้รับ"
        i18n-aria-label
        placeholder="เลขที่คำสั่งซื้อ หรือเบอร์โทรผู้รับ"
        i18n-placeholder
      />
      <app-shop-button i18n type="submit" variant="secondary">ค้นหา</app-shop-button>
      <select
        aria-label="สถานะคำสั่งซื้อ"
        i18n-aria-label
        class="field-select sm:w-44"
        (change)="filter($any($event.target).value)"
      >
        <option i18n value="">ทุกสถานะ</option>
        @for (option of statuses; track option.value) {
          <option [value]="option.value">{{ option.label }}</option>
        }
      </select>
    </form>
    @if (orders.error()) {
      <p class="panel text-sm text-danger" role="alert">{{ message(orders.error()) }}</p>
    } @else if (orders.hasValue()) {
      <p i18n class="mb-2 text-xs text-ink-muted" role="status">
        พบ {{ orders.value().totalItems.toLocaleString(locale) }} คำสั่งซื้อ
      </p>
      <div class="grid items-start gap-3 lg:grid-cols-2">
        @for (item of orders.value().items; track item.order.id) {
          <app-order-card [order]="item.order">
            <div class="mt-3 border-t border-border-subtle pt-3" data-testid="order-recipient">
              @if (item.shipTo.recipientName) {
                <p class="font-medium">
                  {{ item.shipTo.recipientName }} · {{ phone(item.shipTo.phone) }}
                </p>
                <p class="break-words whitespace-pre-line text-ink-muted">
                  {{ item.shipTo.address }}
                </p>
              } @else {
                <p i18n class="text-ink-muted">ลูกค้าลบบัญชีแล้ว</p>
              }
            </div>
          </app-order-card>
        } @empty {
          <p i18n class="panel text-center text-sm text-ink-muted lg:col-span-2">ไม่พบคำสั่งซื้อ</p>
        }
      </div>
      @if (orders.value().totalPages > 1 || page() > 0) {
        <div class="mt-3 flex items-center justify-center gap-3 text-sm">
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
      <div class="grid items-start gap-3 pt-6 lg:grid-cols-2">
        <app-skeleton shape="orders" [count]="2" />
        <app-skeleton shape="orders" [count]="2" />
      </div>
    }
  `,
})
export class AdminOrdersPageComponent {
  readonly locale = LOCALE;
  readonly statuses = Object.entries(ORDER_STATUS_LABELS).map(([value, label]) => ({
    value,
    label,
  }));
  readonly page = signal(0);
  /** Other pages link to an order with its number. */
  readonly query = signal(inject(ActivatedRoute).snapshot.queryParamMap.get('q') ?? '');
  readonly status = signal<OrderStatus | ''>('');
  readonly orders = httpResource<Page<OrderDetail>>(() => {
    const status = this.status();
    return {
      url: '/api/v1/admin/orders',
      params: { q: this.query(), page: this.page(), ...(status && { status }) },
    };
  });
  readonly message = problemMessage;
  readonly phone = formatPhone;

  /** A phone number is found in every way of writing it, also as this page shows it. */
  search(text: string): void {
    const isPhone = /^\s*(?:\+66|0)[\d\s-]*$/.test(text) && text.replace(/\D/g, '').length >= 9;
    this.query.set(isPhone ? `0${subscriberDigits(text)}` : orderNumber(text));
    this.page.set(0);
  }

  filter(status: OrderStatus | ''): void {
    this.status.set(status);
    this.page.set(0);
  }
}
