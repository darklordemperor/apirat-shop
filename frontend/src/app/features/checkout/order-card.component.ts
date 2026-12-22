import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Order } from '../../core/api/api.models';
import { formatDateTime } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import {
  CANCEL_REASON_LABELS,
  ORDER_STATUS_COLORS,
  ORDER_STATUS_LABELS,
  REFUND_STATUS_COLORS,
  REFUND_STATUS_LABELS,
} from './order-status';

@Component({
  selector: 'app-order-card',
  host: { class: 'block' },
  imports: [ProductImageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <article class="panel text-sm" data-testid="order">
      <div class="flex items-start justify-between gap-3">
        <div class="min-w-0">
          <h2 class="font-bold">{{ order().shopName }}</h2>
          <p class="text-xs text-ink-muted">
            เลขที่ <span class="font-mono select-all">{{ number() }}</span>
          </p>
          <p class="text-xs text-ink-muted">สั่งเมื่อ {{ dateTime(order().createdAt) }}</p>
        </div>
        <span
          class="shrink-0 rounded-full px-2.5 py-1 text-xs font-semibold"
          [class]="colors[order().status]"
          data-testid="order-status"
          >{{ labels[order().status] }}</span
        >
      </div>
      <ul class="mt-2 divide-y divide-border-subtle">
        @for (item of order().items; track item.variantId) {
          <li class="flex gap-3 py-2">
            <app-product-image
              class="w-12 shrink-0 text-lg"
              [name]="item.productName"
              [url]="item.imageUrl"
              [lazy]="true"
            />
            <div class="min-w-0">
              <a [routerLink]="['/products', item.productSlug]" class="font-medium hover:underline">
                {{ item.productName }}
              </a>
              <p class="text-xs text-ink-muted">
                {{ item.optionLabel }} {{ price(item.unitPrice) }} × {{ item.quantity }}
              </p>
            </div>
          </li>
        }
      </ul>
      <p class="border-t border-border-subtle pt-2 text-right">
        <span class="text-xs text-ink-muted">รวมค่าจัดส่ง {{ price(order().shippingFee) }}</span>
        @if (discount() > 0) {
          <span class="ml-2 text-xs text-brand-pink">ส่วนลดคูปอง −{{ price(discount()) }}</span>
        }
        <span class="ml-2 font-bold text-brand-violet">{{ price(order().total) }}</span>
      </p>
      @if (order().cancelReason; as reason) {
        <p class="mt-2 text-xs text-ink-muted">เหตุผล: {{ cancelReasons[reason] }}</p>
      }
      @if (order().refundStatus; as refund) {
        <p
          class="mt-2 w-fit rounded-full px-2.5 py-1 text-xs font-semibold"
          [class]="refundColors[refund]"
          data-testid="refund-status"
        >
          {{ refundLabels[refund] }}
        </p>
      }
      <ng-content />
    </article>
  `,
})
export class OrderCardComponent {
  readonly order = input.required<Order>();
  readonly discount = computed(() => this.order().productDiscount + this.order().shippingDiscount);
  /** Short enough to read out loud; customer and seller see the same one. */
  readonly number = computed(() => this.order().id.slice(0, 8).toUpperCase());
  readonly labels = ORDER_STATUS_LABELS;
  readonly colors = ORDER_STATUS_COLORS;
  readonly cancelReasons = CANCEL_REASON_LABELS;
  readonly refundLabels = REFUND_STATUS_LABELS;
  readonly refundColors = REFUND_STATUS_COLORS;
  readonly dateTime = formatDateTime;
  readonly price = formatPrice;
}
