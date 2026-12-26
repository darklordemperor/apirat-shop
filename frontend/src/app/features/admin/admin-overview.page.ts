import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  BookDifference,
  CatalogCounts,
  DeadLetter,
  PlatformSales,
  UserCounts,
} from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { LOCALE } from '../../core/language';
import { formatPrice } from '../../shared/format-price';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { SalesChartComponent } from '../seller/sales-chart.component';

const DEAD_LETTERS = [
  'order-service',
  'mock-payment-service',
  'inventory-service',
  'catalog-service',
  'user-service',
];
const BOOKS = ['mock-payment-service', 'inventory-service'];

/** How the whole platform does, and what waits for an admin. Each service answers for its own part. */
@Component({
  selector: 'app-admin-overview-page',
  imports: [RouterLink, SalesChartComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="space-y-5 text-sm">
      <section class="panel space-y-3" aria-labelledby="waiting-heading">
        <h2 i18n id="waiting-heading" class="font-bold">รอผู้ดูแลระบบ</h2>
        <ul class="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
          @for (item of waiting(); track item.path) {
            <li>
              <a
                [routerLink]="item.path"
                class="flex items-baseline justify-between gap-3 rounded-xl border border-border-subtle px-3 py-2 hover:border-brand-primary"
                data-testid="waiting"
              >
                <span>{{ item.label }}</span>
                @if (item.count === undefined) {
                  @if (item.failed) {
                    <span i18n class="text-xs text-danger">โหลดไม่ได้</span>
                  } @else {
                    <span class="skeleton h-5 w-6"></span>
                  }
                } @else {
                  <span
                    class="text-base font-bold tabular-nums"
                    [class]="item.count > 0 ? 'text-brand-primary' : 'text-ink-muted'"
                    >{{ number(item.count) }}</span
                  >
                }
              </a>
            </li>
          }
        </ul>
      </section>

      <section class="panel space-y-4" aria-labelledby="platform-heading">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <h2 i18n id="platform-heading" class="font-bold">ยอดขายทั้งแพลตฟอร์ม</h2>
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
        <dl class="flex flex-wrap gap-x-10 gap-y-3">
          @for (figure of figures(); track figure.label) {
            <div data-testid="figure">
              <dt class="text-ink-muted">{{ figure.label }}</dt>
              <dd class="text-2xl font-bold">
                @if (figure.value === undefined) {
                  –
                } @else {
                  {{ figure.value }}
                }
              </dd>
              @if (figure.note) {
                <dd class="text-xs text-ink-muted">{{ figure.note }}</dd>
              }
            </div>
          }
        </dl>
        @if (sales.hasValue()) {
          @if (total().orders > 0) {
            <app-sales-chart [days]="sales.value().days" />
            <div>
              <h3 i18n class="font-semibold">ร้านขายดี</h3>
              <ol class="mt-1 divide-y divide-border-subtle">
                @for (shop of sales.value().bestShops; track shop.shopId) {
                  <li class="flex items-baseline justify-between gap-3 py-1.5">
                    <a [routerLink]="['/shops', shop.shopId]" class="truncate hover:underline">{{
                      shop.name
                    }}</a>
                    <span i18n class="shrink-0 text-ink-muted">
                      {{ price(shop.sales) }} · {{ number(shop.orders) }} คำสั่งซื้อ
                    </span>
                  </li>
                }
              </ol>
            </div>
          } @else {
            <p i18n class="text-ink-muted">ยังไม่มียอดขายในช่วงนี้</p>
          }
          <p i18n class="text-xs text-ink-muted">
            นับจากวันที่สั่งซื้อ รวมเก็บเงินปลายทาง เฉพาะคำสั่งซื้อที่ยืนยันแล้วและไม่ถูกยกเลิก หักคูปองของร้านแล้ว
            ไม่รวมค่าจัดส่ง
          </p>
        } @else if (sales.error()) {
          <div role="alert">
            <p class="text-danger">{{ message(sales.error()) }}</p>
            <app-shop-button i18n class="mt-3 block" variant="secondary" (pressed)="sales.reload()"
              >ลองใหม่</app-shop-button
            >
          </div>
        } @else {
          <app-skeleton shape="chart" />
        }
      </section>
    </div>
  `,
})
export class AdminOverviewPageComponent {
  readonly periods = [7, 30, 90];
  readonly days = signal(30);

  readonly sales = httpResource<PlatformSales>(() => this.overviewOf('order-service'));
  readonly catalog = httpResource<CatalogCounts>(() => this.overviewOf('catalog-service'));
  readonly users = httpResource<UserCounts>(() => this.overviewOf('user-service'));
  private readonly deadLetters = DEAD_LETTERS.map((service) =>
    httpResource<readonly DeadLetter[]>(() => `/api/v1/admin/dead-letters/${service}`),
  );
  private readonly differences = BOOKS.map((service) =>
    httpResource<readonly BookDifference[]>(() => `/api/v1/admin/books/${service}`),
  );

  /** `count` is undefined until it is known. */
  readonly waiting = computed(() => {
    const catalog = this.catalog.hasValue() ? this.catalog.value() : undefined;
    const users = this.users.hasValue() ? this.users.value() : undefined;
    const sales = this.sales.hasValue() ? this.sales.value() : undefined;
    const catalogFailed = this.catalog.error() !== undefined;
    return [
      {
        path: '/admin/seller-applications',
        label: $localize`ใบสมัครร้านค้า`,
        count: users?.sellerApplications,
        failed: this.users.error() !== undefined,
      },
      {
        path: '/admin/mall',
        label: $localize`ใบสมัคร Apirat Mall`,
        count: catalog?.mallApplications,
        failed: catalogFailed,
      },
      {
        path: '/admin/returns',
        label: $localize`คำขอคืนสินค้า`,
        count: sales?.disputedReturns,
        failed: this.sales.error() !== undefined,
      },
      {
        path: '/admin/content-reports',
        label: $localize`เนื้อหาที่ถูกรายงาน`,
        count: catalog?.contentReports,
        failed: catalogFailed,
      },
      {
        path: '/admin/chat-reports',
        label: $localize`แชตที่ถูกรายงาน`,
        count: catalog?.chatReports,
        failed: catalogFailed,
      },
      {
        path: '/admin/books',
        label: $localize`ยอดที่ไม่ตรงกัน`,
        ...countAll(this.differences),
      },
      {
        path: '/admin/dead-letters',
        label: $localize`เหตุการณ์ล้มเหลว`,
        ...countAll(this.deadLetters),
      },
    ];
  });

  readonly total = computed(() => {
    const days = this.sales.hasValue() ? this.sales.value().days : [];
    return {
      sales: days.reduce((sum, day) => sum + day.sales, 0),
      orders: days.reduce((sum, day) => sum + day.orders, 0),
    };
  });
  readonly figures = computed(() => {
    const catalog = this.catalog.hasValue() ? this.catalog.value() : undefined;
    const users = this.users.hasValue() ? this.users.value() : undefined;
    const sold = this.sales.hasValue();
    return [
      { label: $localize`ยอดขายสินค้า`, value: sold ? formatPrice(this.total().sales) : undefined },
      {
        label: $localize`คำสั่งซื้อ`,
        value: sold ? this.number(this.total().orders) : undefined,
      },
      {
        label: $localize`ร้านใหม่`,
        value: catalog && this.number(catalog.newShops),
        note: catalog && $localize`ทั้งหมด ${this.number(catalog.shops)} ร้าน`,
      },
      {
        label: $localize`ผู้ใช้ใหม่`,
        value: users && this.number(users.newUsers),
        note: users && $localize`ทั้งหมด ${this.number(users.users)} คน`,
      },
      { label: $localize`สินค้าที่ขายอยู่`, value: catalog && this.number(catalog.products) },
    ];
  });
  readonly price = formatPrice;
  readonly message = problemMessage;

  number(value: number): string {
    return value.toLocaleString(LOCALE);
  }

  private overviewOf(service: string) {
    return { url: `/api/v1/admin/overview/${service}`, params: { days: this.days() } };
  }
}

/** Only when all services answered: a smaller number would look like good news. */
function countAll(
  lists: readonly {
    hasValue(): boolean;
    value(): readonly unknown[] | undefined;
    error(): unknown;
  }[],
): { readonly count: number | undefined; readonly failed: boolean } {
  return {
    count: lists.every((list) => list.hasValue())
      ? lists.reduce((sum, list) => sum + (list.value()?.length ?? 0), 0)
      : undefined,
    failed: lists.some((list) => list.error() !== undefined),
  };
}
