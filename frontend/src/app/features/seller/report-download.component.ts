import { DOCUMENT } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { OrderReportRow, WalletEntry } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { toCsv } from '../../shared/csv';
import { saveFile } from '../../shared/save-file';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { ORDER_STATUS_LABELS, REFUND_STATUS_LABELS } from '../checkout/order-status';
import { WALLET_ENTRY_LABELS } from '../wallet/wallet-entry-labels';

export type ReportKind = 'orders' | 'earnings';

const THAILAND = 'Asia/Bangkok';

/** Lets a shop download its orders or its earnings of a period for a spreadsheet. */
@Component({
  selector: 'app-report-download',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block text-sm' },
  template: `
    <form
      class="flex flex-wrap items-end gap-3"
      (submit)="$event.preventDefault(); download(from.value, to.value)"
    >
      <label class="font-medium">
        <ng-container i18n>ตั้งแต่วันที่ </ng-container>
        <input
          #from
          type="date"
          class="field-input mt-1"
          required
          [max]="today"
          [value]="firstOfMonth"
        />
      </label>
      <label class="font-medium">
        <ng-container i18n>ถึงวันที่ </ng-container>
        <input #to type="date" class="field-input mt-1" required [max]="today" [value]="today" />
      </label>
      <app-shop-button i18n type="submit" variant="secondary" [disabled]="busy()">
        ดาวน์โหลด CSV
      </app-shop-button>
    </form>
    @if (message()) {
      <p class="mt-2 text-danger" role="alert">{{ message() }}</p>
    }
  `,
})
export class ReportDownloadComponent {
  readonly kind = input.required<ReportKind>();

  private readonly api = inject(ShopApi);
  private readonly document = inject(DOCUMENT);
  readonly busy = signal(false);
  readonly message = signal('');
  /** Like "2026-12-31". */
  readonly today = inThailand(new Date().toISOString()).slice(0, 10);
  readonly firstOfMonth = `${this.today.slice(0, 8)}01`;

  async download(from: string, to: string): Promise<void> {
    this.message.set('');
    if (from > to) {
      this.message.set($localize`วันเริ่มต้องไม่อยู่หลังวันสิ้นสุด`);
      return;
    }
    this.busy.set(true);
    try {
      const rows =
        this.kind() === 'orders' ? await this.orders(from, to) : await this.earnings(from, to);
      if (rows.length === 1) {
        this.message.set($localize`ไม่มีรายการในช่วงวันที่นี้`);
        return;
      }
      const file = new Blob([toCsv(rows)], { type: 'text/csv' });
      saveFile(this.document, file, `${this.kind()}-${from}-${to}.csv`);
    } catch (error) {
      this.message.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  private async orders(from: string, to: string): Promise<(string | number | null)[][]> {
    const orders = await this.api.report<OrderReportRow>('/api/v1/seller/orders/report', from, to);
    return [
      [
        $localize`เลขที่คำสั่งซื้อ`,
        $localize`วันที่สั่งซื้อ`,
        $localize`สถานะ`,
        $localize`สินค้า`,
        $localize`จำนวนชิ้น`,
        $localize`ค่าสินค้า`,
        $localize`ส่วนลดสินค้า`,
        $localize`ค่าจัดส่ง`,
        $localize`ส่วนลดค่าจัดส่ง`,
        $localize`ผู้ออกส่วนลด`,
        $localize`ใช้แต้ม (แพลตฟอร์มออกให้)`,
        $localize`ลูกค้าจ่าย`,
        $localize`คืนเงินลูกค้า`,
        $localize`สถานะการคืนเงิน`,
      ],
      ...orders.map((order) => [
        shortId(order.id),
        inThailand(order.createdAt),
        ORDER_STATUS_LABELS[order.status],
        order.products,
        order.units,
        order.subtotal,
        order.productDiscount,
        order.shippingFee,
        order.shippingDiscount,
        discountPayer(order),
        order.pointsDiscount,
        order.total,
        order.refund,
        order.refundStatus && REFUND_STATUS_LABELS[order.refundStatus],
      ]),
    ];
  }

  private async earnings(from: string, to: string): Promise<(string | number | null)[][]> {
    const entries = await this.api.report<WalletEntry>('/api/v1/seller/wallet/report', from, to);
    return [
      [
        $localize`วันที่`,
        $localize`รายการ`,
        $localize`เลขที่คำสั่งซื้อ`,
        $localize`จำนวนเงิน`,
        $localize`ค่าธรรมเนียมที่หักแล้ว`,
        $localize`ยอดคงเหลือ`,
      ],
      ...entries.map((entry) => [
        inThailand(entry.createdAt),
        WALLET_ENTRY_LABELS[entry.kind],
        entry.kind === 'SALE' ? shortId(entry.referenceId) : null,
        entry.amount,
        entry.commission,
        entry.balanceAfter,
      ]),
    ];
  }
}

/** The number people see everywhere else. */
function shortId(id: string): string {
  return id.slice(0, 8).toUpperCase();
}

/** Spreadsheets understand "2026-12-31 13:45:00" in every language. Swedish writes it like that. */
function inThailand(time: string): string {
  return new Date(time).toLocaleString('sv-SE', { timeZone: THAILAND });
}

function discountPayer(order: OrderReportRow): string | null {
  if (order.productDiscount + order.shippingDiscount === 0) {
    return null;
  }
  return order.discountByShop ? $localize`ร้าน` : $localize`แพลตฟอร์ม`;
}
