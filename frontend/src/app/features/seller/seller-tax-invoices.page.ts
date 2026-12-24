import { DOCUMENT } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { IssuedInvoice } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { LOCALE } from '../../core/language';
import { toCsv } from '../../shared/csv';
import { formatDate, inThailand } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { saveFile } from '../../shared/save-file';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

/** The file has all of them. */
const SHOWN = 100;

/** The tax invoices that a shop gave out in a month, with their sums, and as a file. */
@Component({
  selector: 'app-seller-tax-invoices-page',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <div>
        <h1 i18n class="text-xl font-bold text-ink-primary">ใบกำกับภาษีของร้าน (จำลอง)</h1>
        <p i18n class="text-sm text-ink-muted">ลูกค้าเป็นผู้ขอหลังจากได้รับสินค้า เลขที่เรียงต่อกันไม่มีเว้น</p>
      </div>
      <div class="flex flex-wrap items-center gap-3 text-sm">
        <app-shop-button variant="secondary" (pressed)="move(-1)">
          <span aria-hidden="true">←</span>
          <span i18n class="sr-only">เดือนก่อน</span>
        </app-shop-button>
        <p class="min-w-32 text-center font-semibold" role="status">{{ monthName() }}</p>
        <app-shop-button variant="secondary" [disabled]="month() >= thisMonth" (pressed)="move(1)">
          <span aria-hidden="true">→</span>
          <span i18n class="sr-only">เดือนถัดไป</span>
        </app-shop-button>
        <app-shop-button
          i18n
          class="ml-auto"
          variant="secondary"
          [disabled]="!invoices.hasValue() || invoices.value().length === 0"
          (pressed)="download()"
        >
          ดาวน์โหลด CSV
        </app-shop-button>
      </div>

      @if (invoices.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(invoices.error()) }}</p>
      } @else if (invoices.hasValue()) {
        @if (invoices.value().length === 0) {
          <p i18n class="panel text-center text-sm text-ink-muted">ไม่มีใบกำกับภาษีในเดือนนี้</p>
        } @else {
          <dl class="grid grid-cols-2 gap-3 text-sm sm:grid-cols-4">
            <div class="panel">
              <dt i18n class="text-ink-muted">จำนวนใบ</dt>
              <dd class="text-lg font-bold">{{ invoices.value().length }}</dd>
            </div>
            <div class="panel">
              <dt i18n class="text-ink-muted">มูลค่าก่อนภาษี</dt>
              <dd class="text-lg font-bold">{{ price(sum().net) }}</dd>
            </div>
            <div class="panel">
              <dt i18n class="text-ink-muted">ภาษีมูลค่าเพิ่ม 7%</dt>
              <dd class="text-lg font-bold" data-testid="vat-sum">{{ price(sum().vat) }}</dd>
            </div>
            <div class="panel">
              <dt i18n class="text-ink-muted">รวมทั้งหมด</dt>
              <dd class="text-lg font-bold">{{ price(sum().total) }}</dd>
            </div>
          </dl>
          <ul class="panel divide-y divide-border-subtle py-0 text-sm">
            @for (invoice of shown(); track invoice.number) {
              <li class="flex flex-wrap justify-between gap-x-4 gap-y-1 py-3" data-testid="invoice">
                <div class="min-w-0">
                  <p class="font-mono font-semibold">{{ invoice.number }}</p>
                  <p class="break-words">
                    @if (invoice.name) {
                      {{ invoice.name }}
                    } @else {
                      <span i18n class="text-ink-muted">ลูกค้าลบบัญชีแล้ว</span>
                    }
                  </p>
                  <p class="text-xs text-ink-muted">
                    {{ day(invoice.issuedAt) }} ·
                    <ng-container i18n>คำสั่งซื้อ</ng-container>
                    {{ orderNumber(invoice) }}
                  </p>
                </div>
                <div class="ml-auto text-right">
                  <p class="font-semibold">{{ price(invoice.total) }}</p>
                  <p i18n class="text-xs text-ink-muted">ภาษี {{ price(invoice.vat) }}</p>
                </div>
              </li>
            }
          </ul>
          @if (invoices.value().length > shown().length) {
            <p i18n class="text-center text-xs text-ink-muted">
              แสดง {{ shown().length }} ใบแรก ดูทั้งหมดได้ในไฟล์ CSV
            </p>
          }
        }
      } @else {
        <app-skeleton shape="orders" [count]="3" />
      }
    </section>
  `,
})
export class SellerTaxInvoicesPageComponent {
  private readonly document = inject(DOCUMENT);

  /** Like "2026-12". */
  readonly thisMonth = inThailand(new Date().toISOString()).slice(0, 7);
  readonly month = signal(this.thisMonth);
  readonly monthName = computed(() =>
    new Date(`${this.month()}-01`).toLocaleDateString(LOCALE, {
      month: 'long',
      year: 'numeric',
      timeZone: 'UTC',
    }),
  );
  readonly invoices = httpResource<readonly IssuedInvoice[]>(() => ({
    url: '/api/v1/seller/orders/tax-invoices',
    params: { from: `${this.month()}-01`, to: lastDayOf(this.month()) },
  }));
  readonly shown = computed(() =>
    this.invoices.hasValue() ? this.invoices.value().slice(0, SHOWN) : [],
  );
  readonly sum = computed(() => {
    const all = this.invoices.hasValue() ? this.invoices.value() : [];
    const add = (part: 'net' | 'vat' | 'total') =>
      Math.round(all.reduce((sum, invoice) => sum + invoice[part], 0) * 100) / 100;
    return { net: add('net'), vat: add('vat'), total: add('total') };
  });
  readonly price = formatPrice;
  readonly message = problemMessage;
  readonly day = (time: string) => formatDate(inThailand(time).slice(0, 10));

  move(months: number): void {
    const day = new Date(`${this.month()}-01`);
    day.setUTCMonth(day.getUTCMonth() + months);
    this.month.set(day.toISOString().slice(0, 7));
  }

  orderNumber(invoice: IssuedInvoice): string {
    return invoice.orderId.slice(0, 8).toUpperCase();
  }

  download(): void {
    const rows = this.invoices.hasValue() ? this.invoices.value() : [];
    const file = toCsv([
      [
        $localize`วันที่ออก`,
        $localize`เลขที่`,
        $localize`คำสั่งซื้อ`,
        $localize`ผู้ซื้อ`,
        $localize`เลขประจำตัวผู้เสียภาษี`,
        $localize`มูลค่าก่อนภาษี`,
        $localize`ภาษีมูลค่าเพิ่ม 7%`,
        $localize`รวมทั้งหมด`,
      ],
      ...rows.map((invoice) => [
        inThailand(invoice.issuedAt).slice(0, 10),
        invoice.number,
        this.orderNumber(invoice),
        invoice.name,
        withDashes(invoice.taxId),
        invoice.net,
        invoice.vat,
        invoice.total,
      ]),
    ]);
    const name = `tax-invoices-${this.month()}.csv`;
    saveFile(this.document, new Blob([file], { type: 'text/csv' }), name);
  }
}

function lastDayOf(month: string): string {
  const day = new Date(`${month}-01`);
  day.setUTCMonth(day.getUTCMonth() + 1, 0);
  return day.toISOString().slice(0, 10);
}

/** As on paper. A spreadsheet would read plain digits as a number and drop the zero that companies start with. */
function withDashes(taxId: string): string {
  return taxId.replace(/^(\d)(\d{4})(\d{5})(\d{2})(\d)$/, '$1-$2-$3-$4-$5');
}
