import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { OrderDetail, Payment } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { formatDateTime } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { formatPhone } from '../../shared/phone-number';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { REFUND_STATUS_LABELS, returnedQuantity, wasPaid } from './order-status';

/** One order on one sheet of paper. The browser prints it or saves it as a PDF. */
@Component({
  selector: 'app-receipt-page',
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'mx-auto block max-w-2xl' },
  template: `
    <div class="mb-3 flex items-center justify-between gap-3 print:hidden">
      <a routerLink="/orders" class="text-sm font-medium text-brand-primary hover:underline">
        ← คำสั่งซื้อของฉัน
      </a>
      @if (detail.hasValue() && paid(detail.value().order)) {
        <app-shop-button (pressed)="print()">พิมพ์หรือบันทึก PDF</app-shop-button>
      }
    </div>

    @if (detail.error()) {
      <p class="panel text-sm text-danger" role="alert">{{ message(detail.error()) }}</p>
    } @else if (!detail.hasValue()) {
      <p class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
    } @else {
      @let order = detail.value().order;
      @let shipTo = detail.value().shipTo;
      @if (!paid(order)) {
        <p class="panel text-sm">คำสั่งซื้อนี้ยังไม่ได้ชำระเงิน จึงไม่มีใบเสร็จ</p>
      } @else {
        <article
          class="panel space-y-5 text-sm print:border-0 print:p-0"
          aria-labelledby="receipt-heading"
        >
          <header class="flex flex-wrap items-start justify-between gap-3">
            <div>
              <h1 id="receipt-heading" class="text-xl font-bold">ใบเสร็จรับเงิน</h1>
              <p class="text-ink-muted">Apirat Shop</p>
            </div>
            <dl class="grid grid-cols-[auto_auto] gap-x-3">
              <dt class="text-ink-muted">เลขที่</dt>
              <dd class="text-right font-mono">{{ order.id.slice(0, 8).toUpperCase() }}</dd>
              <dt class="text-ink-muted">วันที่สั่งซื้อ</dt>
              <dd class="text-right">{{ dateTime(order.createdAt) }}</dd>
              @if (payment.hasValue()) {
                <dt class="text-ink-muted">ชำระด้วย</dt>
                <dd class="text-right">
                  {{ payment.value().fromWallet ? 'กระเป๋าเงิน' : 'ผู้ให้บริการชำระเงิน (จำลอง)' }}
                </dd>
              }
            </dl>
          </header>
          <div class="grid gap-4 sm:grid-cols-2 print:grid-cols-2">
            <section>
              <h2 class="font-semibold">ผู้ขาย</h2>
              <p>{{ order.shopName }}</p>
            </section>
            <section>
              <h2 class="font-semibold">ผู้รับสินค้า</h2>
              <p>{{ shipTo.recipientName }} · {{ phone(shipTo.phone) }}</p>
              <p class="break-words whitespace-pre-line text-ink-muted">{{ shipTo.address }}</p>
            </section>
          </div>
          <table class="w-full">
            <thead>
              <tr class="border-b border-border-subtle text-left">
                <th scope="col" class="py-2 font-semibold">รายการ</th>
                <th scope="col" class="py-2 text-right font-semibold">จำนวน</th>
                <th scope="col" class="py-2 pl-3 text-right font-semibold">รวม</th>
              </tr>
            </thead>
            <tbody>
              @for (item of order.items; track item.variantId) {
                <tr class="break-inside-avoid border-b border-border-subtle align-top">
                  <td class="py-2">
                    {{ item.productName }}
                    <span class="block text-xs text-ink-muted">
                      {{ item.optionLabel }} {{ price(item.unitPrice) }} / ชิ้น
                      @if (returned(order, item); as quantity) {
                        · คืนแล้ว {{ quantity }} ชิ้น
                      }
                    </span>
                  </td>
                  <td class="py-2 text-right">{{ item.quantity }}</td>
                  <td class="py-2 pl-3 text-right">{{ price(item.unitPrice * item.quantity) }}</td>
                </tr>
              }
            </tbody>
          </table>
          <dl class="ml-auto grid max-w-xs grid-cols-2 gap-1">
            <dt class="text-ink-muted">ค่าสินค้า</dt>
            <dd class="text-right">{{ price(order.subtotal) }}</dd>
            <dt class="text-ink-muted">ค่าจัดส่ง</dt>
            <dd class="text-right">{{ price(order.shippingFee) }}</dd>
            @if (order.productDiscount + order.shippingDiscount > 0) {
              <dt class="text-ink-muted">ส่วนลดคูปอง</dt>
              <dd class="text-right">
                −{{ price(order.productDiscount + order.shippingDiscount) }}
              </dd>
            }
            <dt class="font-bold">รวมทั้งหมด</dt>
            <dd class="text-right font-bold" data-testid="receipt-total">
              {{ price(order.total) }}
            </dd>
          </dl>
          @if (order.refundStatus; as refund) {
            <p class="font-semibold" data-testid="receipt-refund">
              @if (order.returnRequest; as request) {
                คืนสินค้าแล้ว: {{ refundLabels[refund] }} {{ price(request.refundAmount) }}
              } @else {
                คำสั่งซื้อนี้ถูกยกเลิก: {{ refundLabels[refund] }}
              }
            </p>
          }
          <p class="text-xs text-ink-muted">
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
