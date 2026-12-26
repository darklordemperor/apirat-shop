import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import { ProductInterestComponent } from './product-interest.component';
import { ReportDownloadComponent } from './report-download.component';
import { RouterLink } from '@angular/router';
import { SalesSummary } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { formatPrice } from '../../shared/format-price';
import { SalesChartComponent } from './sales-chart.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

@Component({
  selector: 'app-sales-summary',
  imports: [
    ProductInterestComponent,
    ReportDownloadComponent,
    RouterLink,
    SalesChartComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <section class="panel space-y-4" aria-labelledby="sales-heading">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <h2 i18n id="sales-heading" class="font-bold">ยอดขาย</h2>
        <select
          #period
          aria-label="ช่วงเวลา"
          i18n-aria-label
          class="field-select w-40"
          (change)="days.set(+period.value)"
        >
          @for (option of periods; track option) {
            <option i18n [value]="option" [selected]="option === days()">
              {{ option }} วันล่าสุด
            </option>
          }
        </select>
      </div>
      @if (summary.hasValue()) {
        <dl class="flex flex-wrap gap-x-10 gap-y-3">
          <div>
            <dt i18n class="text-sm text-ink-muted">ยอดขายสินค้า</dt>
            <dd class="text-2xl font-bold" data-testid="total-sales">{{ price(total().sales) }}</dd>
          </div>
          <div>
            <dt i18n class="text-sm text-ink-muted">คำสั่งซื้อ</dt>
            <dd class="text-2xl font-bold">{{ total().orders.toLocaleString('en-US') }}</dd>
          </div>
        </dl>
        @if (total().orders > 0) {
          <app-sales-chart [days]="summary.value().days" />
          <div>
            <h3 i18n class="text-sm font-semibold">สินค้าขายดี</h3>
            <ol class="mt-1 divide-y divide-border-subtle text-sm">
              @for (item of summary.value().bestSellers; track item.productId) {
                <li class="flex items-baseline justify-between gap-3 py-1.5">
                  <a [routerLink]="['/products', item.slug]" class="truncate hover:underline">{{
                    item.name
                  }}</a>
                  <span i18n class="shrink-0 text-ink-muted">
                    {{ item.units.toLocaleString('en-US') }} ชิ้น
                  </span>
                </li>
              }
            </ol>
          </div>
        } @else {
          <p i18n class="text-sm text-ink-muted">ยังไม่มียอดขายในช่วงนี้</p>
        }
        <p i18n class="text-xs text-ink-muted">
          นับจากวันที่สั่งซื้อ รวมเก็บเงินปลายทาง เฉพาะคำสั่งซื้อที่ยืนยันแล้วและไม่ถูกยกเลิก หักคูปองของร้านแล้ว ไม่รวมค่าจัดส่ง
          และยังไม่หักค่าธรรมเนียม
        </p>
        <details class="text-sm" (toggle)="interestOpen.set($any($event.target).open)">
          <summary i18n class="cursor-pointer font-medium text-brand-primary">
            การดู ใส่ตะกร้า และซื้อสินค้า
          </summary>
          @if (interestOpen()) {
            <app-product-interest class="mt-3" [days]="days()" />
          }
        </details>
        <details class="text-sm">
          <summary i18n class="cursor-pointer font-medium text-brand-primary">
            ดาวน์โหลดคำสั่งซื้อ
          </summary>
          <app-report-download class="mt-3" kind="orders" />
        </details>
      } @else if (summary.error()) {
        <p class="text-sm text-danger" role="alert">{{ message(summary.error()) }}</p>
      } @else {
        <app-skeleton shape="chart" />
      }
    </section>
  `,
})
export class SalesSummaryComponent {
  readonly periods = [7, 30, 90];
  readonly days = signal(30);
  readonly summary = httpResource<SalesSummary>(() => ({
    url: '/api/v1/seller/orders/summary',
    params: { days: this.days() },
  }));
  readonly interestOpen = signal(false);
  readonly total = computed(() => {
    const days = this.summary.hasValue() ? this.summary.value().days : [];
    return {
      sales: days.reduce((sum, day) => sum + day.sales, 0),
      orders: days.reduce((sum, day) => sum + day.orders, 0),
    };
  });
  readonly price = formatPrice;
  readonly message = problemMessage;
}
