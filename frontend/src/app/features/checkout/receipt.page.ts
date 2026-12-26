import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { OrderDetail, Payment } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { formatDateTime } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { formatPhone } from '../../shared/phone-number';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { REFUND_STATUS_LABELS, returnedQuantity, wasPaid } from './order-status';

/** One order on one sheet of paper. The browser prints it or saves it as a PDF. */
@Component({
  selector: 'app-receipt-page',
  imports: [RouterLink, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'mx-auto block max-w-2xl' },
  template: `
    <div class="mb-3 flex items-center justify-between gap-3 print:hidden">
      <a i18n routerLink="/orders" class="text-sm font-medium text-brand-primary hover:underline">
        ← คำสั่งซื้อของฉัน
      </a>
      @if (detail.hasValue() && paid(detail.value().order)) {
        <app-shop-button i18n (pressed)="print()">พิมพ์หรือบันทึก PDF</app-shop-button>
      }
    </div>

    @if (detail.error()) {
      <p class="panel text-sm text-danger" role="alert">{{ message(detail.error()) }}</p>
    } @else if (!detail.hasValue()) {
      <app-skeleton class="panel" shape="lines" [count]="12" />
    } @else {
      @let order = detail.value().order;
      @let shipTo = detail.value().shipTo;
      @if (!paid(order)) {
        <p i18n class="panel text-sm">คำสั่งซื้อนี้ยังไม่ได้ชำระเงิน จึงไม่มีใบเสร็จ</p>
      } @else {
        <article
          class="panel space-y-5 text-sm print:border-0 print:p-0"
          aria-labelledby="receipt-heading"
        >
          <header class="flex flex-wrap items-start justify-between gap-3">
            <div>
              <h1 i18n id="receipt-heading" class="text-xl font-bold">ใบเสร็จรับเงิน</h1>
              <p class="text-ink-muted">Apirat Shop</p>
            </div>
            <dl class="grid grid-cols-[auto_auto] gap-x-3">
              <dt i18n class="text-ink-muted">เลขที่</dt>
              <dd class="text-right font-mono">{{ order.id.slice(0, 8).toUpperCase() }}</dd>
              <dt i18n class="text-ink-muted">วันที่สั่งซื้อ</dt>
              <dd class="text-right">{{ dateTime(order.createdAt) }}</dd>
              @if (order.cash) {
                <dt i18n class="text-ink-muted">ชำระด้วย</dt>
                <dd i18n class="text-right">เงินสดปลายทาง</dd>
              } @else if (payment.hasValue()) {
                <dt i18n class="text-ink-muted">ชำระด้วย</dt>
                <dd class="text-right">
                  @if (payment.value().fromWallet) {
                    <ng-container i18n>กระเป๋าเงิน</ng-container>
                  } @else {
                    <ng-container i18n>ผู้ให้บริการชำระเงิน (จำลอง)</ng-container>
                  }
                </dd>
              }
            </dl>
          </header>
          <div class="grid gap-4 sm:grid-cols-2 print:grid-cols-2">
            <section>
              <h2 i18n class="font-semibold">ผู้ขาย</h2>
              <p>{{ order.shopName }}</p>
            </section>
            <section>
              <h2 i18n class="font-semibold">ผู้รับสินค้า</h2>
              <p>{{ shipTo.recipientName }} · {{ phone(shipTo.phone) }}</p>
              <p class="break-words whitespace-pre-line text-ink-muted">{{ shipTo.address }}</p>
              @if (detail.value().gift; as gift) {
                <p i18n class="mt-1 font-medium" data-testid="gift">ส่งเป็นของขวัญ</p>
                <p class="break-words whitespace-pre-line text-ink-muted">{{ gift.message }}</p>
              }
            </section>
          </div>
          <table class="w-full">
            <thead>
              <tr class="border-b border-border-subtle text-left">
                <th i18n scope="col" class="py-2 font-semibold">รายการ</th>
                <th i18n scope="col" class="py-2 text-right font-semibold">จำนวน</th>
                <th i18n scope="col" class="py-2 pl-3 text-right font-semibold">รวม</th>
              </tr>
            </thead>
            <tbody>
              @for (item of order.items; track item.variantId) {
                <tr class="break-inside-avoid border-b border-border-subtle align-top">
                  <td class="py-2">
                    {{ item.productName }}
                    <span class="block text-xs text-ink-muted">
                      <ng-container i18n
                        >{{ item.optionLabel }} {{ price(item.unitPrice) }} / ชิ้น
                      </ng-container>
                      @if (item.discount > 0) {
                        <ng-container i18n>· โปรโมชัน −{{ price(item.discount) }}</ng-container>
                      }
                      @if (returned(order, item); as quantity) {
                        <ng-container i18n>· คืนแล้ว {{ quantity }} ชิ้น</ng-container>
                      }
                    </span>
                  </td>
                  <td class="py-2 text-right">{{ item.quantity }}</td>
                  <td class="py-2 pl-3 text-right">
                    {{ price(item.unitPrice * item.quantity - item.discount) }}
                  </td>
                </tr>
              }
            </tbody>
          </table>
          <dl class="ml-auto grid max-w-xs grid-cols-2 gap-1">
            <dt i18n class="text-ink-muted">ค่าสินค้า</dt>
            <dd class="text-right">{{ price(order.subtotal) }}</dd>
            <dt i18n class="text-ink-muted">ค่าจัดส่ง</dt>
            <dd class="text-right">{{ price(order.shippingFee) }}</dd>
            @if (order.productDiscount + order.shippingDiscount > 0) {
              <dt i18n class="text-ink-muted">ส่วนลดคูปอง</dt>
              <dd class="text-right">
                −{{ price(order.productDiscount + order.shippingDiscount) }}
              </dd>
            }
            @if (order.pointsDiscount > 0) {
              <dt i18n class="text-ink-muted">ใช้แต้ม</dt>
              <dd class="text-right">−{{ price(order.pointsDiscount) }}</dd>
            }
            <dt i18n class="font-bold">รวมทั้งหมด</dt>
            <dd class="text-right font-bold" data-testid="receipt-total">
              {{ price(order.total) }}
            </dd>
          </dl>
          @if (order.refundStatus; as refund) {
            <p class="font-semibold" data-testid="receipt-refund">
              @if (order.returnRequest; as request) {
                <ng-container i18n
                  >คืนสินค้าแล้ว: {{ refundLabels[refund] }}
                  {{ price(request.refundAmount) }}</ng-container
                >
              } @else {
                <ng-container i18n>คำสั่งซื้อนี้ถูกยกเลิก: {{ refundLabels[refund] }}</ng-container>
              }
            </p>
          }
          <p i18n class="text-xs text-ink-muted">
            ออกโดยระบบร้านค้าจำลอง ไม่มีการชำระเงินจริง และไม่ใช่ใบกำกับภาษี
          </p>
        </article>
      }
    }
  `,
})
export class ReceiptPageComponent {
  private readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '';

  readonly detail = httpResource<OrderDetail>(
    () => `/api/v1/orders/${encodeURIComponent(this.id)}`,
  );
  /** An error only hides how it was paid. */
  readonly payment = httpResource<Payment>(() =>
    this.detail.hasValue() && wasPaid(this.detail.value().order)
      ? `/api/v1/payments/${this.detail.value().order.checkoutId}`
      : undefined,
  );

  readonly paid = wasPaid;
  readonly returned = returnedQuantity;
  readonly refundLabels = REFUND_STATUS_LABELS;
  readonly message = problemMessage;
  readonly dateTime = formatDateTime;
  readonly phone = formatPhone;
  readonly price = formatPrice;

  print(): void {
    window.print();
  }
}
