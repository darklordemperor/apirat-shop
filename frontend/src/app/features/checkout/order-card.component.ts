import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Order } from '../../core/api/api.models';
import { formatDate, formatDateTime } from '../../shared/format-date-time';
import { formatPrice, formatWeight } from '../../shared/format-price';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import {
  CANCEL_REASON_LABELS,
  cashToCollect,
  deliveryName,
  EXCHANGE_STATUS_LABELS,
  ORDER_STATUS_COLORS,
  orderStatusLabel,
  REFUND_STATUS_COLORS,
  REFUND_STATUS_LABELS,
  returnAccepted,
} from './order-status';
import { ParcelProgressComponent } from './parcel-progress.component';

@Component({
  selector: 'app-order-card',
  host: { class: 'block' },
  imports: [ParcelProgressComponent, ProductImageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <article class="panel text-sm" data-testid="order">
      <div class="flex items-start justify-between gap-3">
        <div class="min-w-0">
          <h2 class="font-bold">{{ order().shopName }}</h2>
          <p i18n class="text-xs text-ink-muted">
            เลขที่ <span class="font-mono select-all">{{ number() }}</span>
          </p>
          <p i18n class="text-xs text-ink-muted">สั่งเมื่อ {{ dateTime(order().createdAt) }}</p>
        </div>
        <span
          class="shrink-0 rounded-full px-2.5 py-1 text-xs font-semibold"
          [class]="colors[order().status]"
          data-testid="order-status"
          >{{ statusLabel(order()) }}</span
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
                @if (item.discount > 0) {
                  <span i18n class="discount">โปรโมชัน −{{ price(item.discount) }}</span>
                }
              </p>
            </div>
          </li>
        }
      </ul>
      <p class="border-t border-border-subtle pt-2 text-right">
        <span i18n class="text-xs text-ink-muted">รวมค่าจัดส่ง {{ price(order().shippingFee) }}</span>
        @if (discount() > 0) {
          <span i18n class="discount ml-2 text-xs">ส่วนลดคูปอง −{{ price(discount()) }}</span>
        }
        @if (order().pointsDiscount > 0) {
          <span i18n class="discount ml-2 text-xs">ใช้แต้ม −{{ price(order().pointsDiscount) }}</span>
        }
        <span class="ml-2 font-bold text-brand-primary">{{ price(order().total) }}</span>
      </p>
      @if (order().cash) {
        <p class="mt-1 text-right text-xs font-medium" data-testid="cash">
          @if (toCollect(); as amount) {
            <ng-container i18n>เก็บเงินปลายทาง {{ price(amount) }}</ng-container>
          } @else if (order().cash?.collectedAt) {
            <ng-container i18n>จ่ายปลายทางแล้ว</ng-container>
          } @else {
            <ng-container i18n>เก็บเงินปลายทาง</ng-container>
          }
        </p>
      }
      @if (order().shipment; as shipment) {
        <app-parcel-progress
          class="mt-2"
          data-testid="shipment"
          [shipment]="shipment"
          [open]="order().status === 'SHIPPED'"
        />
      } @else if (order().delivery; as delivery) {
        <p i18n class="mt-2 text-xs text-ink-muted" data-testid="delivery">
          {{ deliveryName(delivery.carrier) }} · น้ำหนัก {{ weight(delivery.weightGrams) }}
        </p>
        @if (delivery.shipsOn && order().status !== 'CANCELLED') {
          <p i18n class="text-xs font-medium text-brand-primary" data-testid="ships-on">
            สั่งจอง · ร้านเริ่มส่ง {{ date(delivery.shipsOn) }}
          </p>
        }
      }
      @if (order().cancelReason; as reason) {
        <p i18n class="mt-2 text-xs text-ink-muted">เหตุผล: {{ cancelReasons[reason] }}</p>
      }
      @if (order().exchange; as exchange) {
        <div
          class="mt-2 space-y-1 border-t border-border-subtle pt-2 break-words whitespace-pre-line"
          data-testid="exchange"
        >
          <p>
            <span i18n class="font-semibold">เปลี่ยนสินค้า:</span>
            {{ exchanged() }} → {{ exchange.replacementOptionLabel }} × {{ exchange.quantity }}
          </p>
          <p>
            <span i18n class="font-semibold">สถานะการเปลี่ยน:</span>
            {{ exchangeLabels[exchange.status] }}
          </p>
          <!-- Empty after the customer deleted the account -->
          @if (exchange.reason) {
            <p><span i18n class="font-semibold">เหตุผลที่ขอเปลี่ยน:</span> {{ exchange.reason }}</p>
          }
          @if (exchange.refusal) {
            <p><span i18n class="font-semibold">ร้านไม่รับเปลี่ยน:</span> {{ exchange.refusal }}</p>
          }
          @if (exchange.shipment; as shipment) {
            <p i18n class="font-semibold">พัสดุที่ส่งคืนร้าน</p>
            <app-parcel-progress [shipment]="shipment" [open]="exchange.status === 'ACCEPTED'" />
          }
        </div>
      }
      @if (order().returnRequest; as request) {
        <div
          class="mt-2 space-y-1 border-t border-border-subtle pt-2 break-words whitespace-pre-line"
          data-testid="return"
        >
          <p>
            <span class="font-semibold">
              @if (accepted()) {
                <ng-container i18n>คืนแล้ว:</ng-container>
              } @else {
                <ng-container i18n>ขอคืน:</ng-container>
              }
            </span>
            {{ returned() }}
          </p>
          <p><span i18n class="font-semibold">ยอดคืนเงิน:</span> {{ price(request.refundAmount) }}</p>
          @if (request.pointsBack > 0) {
            <p><span i18n class="font-semibold">แต้มที่คืน:</span> {{ request.pointsBack }}</p>
          }
          <!-- Empty after the customer deleted the account -->
          @if (request.reason) {
            <p><span i18n class="font-semibold">เหตุผลที่ขอคืน:</span> {{ request.reason }}</p>
          }
          @if (request.refusal) {
            <p><span i18n class="font-semibold">ร้านไม่รับคืน:</span> {{ request.refusal }}</p>
          }
          @if (request.decision) {
            <p><span i18n class="font-semibold">ผู้ดูแลระบบตัดสิน:</span> {{ request.decision }}</p>
          }
          @if (request.shipment; as shipment) {
            <p i18n class="font-semibold">พัสดุที่ส่งคืน</p>
            <app-parcel-progress [shipment]="shipment" [open]="!request.restockedAt" />
          }
        </div>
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
  readonly accepted = computed(() => returnAccepted(this.order()));
  /** What the customer got first. */
  readonly exchanged = computed(() => {
    const { items, exchange } = this.order();
    const item = items.find((bought) => bought.variantId === exchange?.variantId);
    return `${item?.productName} ${item?.optionLabel}`;
  });
  /** What the customer wants to return, or returned. */
  readonly returned = computed(() => {
    const { items, returnRequest } = this.order();
    return (returnRequest?.items ?? [])
      .map(({ variantId, quantity }) => {
        const item = items.find((bought) => bought.variantId === variantId);
        return `${item?.productName} ${item?.optionLabel} × ${quantity}`.replace(/ {2,}/, ' ');
      })
      .join(', ');
  });
  /** Short enough to read out loud; customer and seller see the same one. */
  readonly number = computed(() => this.order().id.slice(0, 8).toUpperCase());
  readonly statusLabel = orderStatusLabel;
  readonly toCollect = computed(() => cashToCollect(this.order()));
  readonly colors = ORDER_STATUS_COLORS;
  readonly exchangeLabels = EXCHANGE_STATUS_LABELS;
  readonly cancelReasons = CANCEL_REASON_LABELS;
  readonly deliveryName = deliveryName;
  readonly weight = formatWeight;
  readonly refundLabels = REFUND_STATUS_LABELS;
  readonly refundColors = REFUND_STATUS_COLORS;
  readonly dateTime = formatDateTime;
  readonly date = formatDate;
  readonly price = formatPrice;
}
