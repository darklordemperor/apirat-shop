import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ProductViews, ShopInterest } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

const NO_INTEREST = { carted: 0, bought: 0 };

/** From looking at a product to buying it, for the shop and for the products that are looked at most. */
@Component({
  selector: 'app-product-interest',
  imports: [RouterLink, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-4' },
  template: `
    @let error = views.error() ?? interest.error();
    @if (error) {
      <p class="text-sm text-danger" role="alert">{{ message(error) }}</p>
    } @else if (views.hasValue() && interest.hasValue()) {
      <dl class="grid grid-cols-3 gap-3" data-testid="interest-total">
        <div>
          <dt i18n class="text-sm text-ink-muted">ดูสินค้า</dt>
          <dd class="text-xl font-bold">{{ count(views.value().total) }}</dd>
        </div>
        <div>
          <dt i18n class="text-sm text-ink-muted">ใส่ตะกร้า</dt>
          <dd class="text-xl font-bold">{{ count(interest.value().total.carted) }}</dd>
          <dd i18n class="text-xs text-ink-muted">
            {{ share(interest.value().total.carted, views.value().total) }} ของที่ดู
          </dd>
        </div>
        <div>
          <dt i18n class="text-sm text-ink-muted">ซื้อ</dt>
          <dd class="text-xl font-bold">{{ count(interest.value().total.bought) }}</dd>
          <dd i18n class="text-xs text-ink-muted">
            {{ share(interest.value().total.bought, views.value().total) }} ของที่ดู
          </dd>
        </div>
      </dl>
      @if (rows().length > 0) {
        <label class="flex items-center gap-2">
          <input
            type="checkbox"
            class="accent-brand-primary"
            [checked]="onlyUnsold()"
            (change)="onlyUnsold.set(!onlyUnsold())"
          />
          <ng-container i18n>เฉพาะสินค้าที่มีคนดูแต่ไม่มีคนซื้อ</ng-container>
        </label>
        <div class="max-h-96 overflow-auto">
          <table class="w-full">
            <thead class="sticky top-0 bg-surface-card">
              <tr class="border-b border-border-subtle">
                <th i18n scope="col" class="py-2 text-left font-semibold">สินค้า</th>
                <th i18n scope="col" class="py-2 pl-3 text-right font-semibold">ดู</th>
                <th i18n scope="col" class="py-2 pl-3 text-right font-semibold">ใส่ตะกร้า</th>
                <th i18n scope="col" class="py-2 pl-3 text-right font-semibold">ซื้อ</th>
                <!-- Phones have no room for it -->
                <th
                  i18n
                  scope="col"
                  class="hidden py-2 pl-3 text-right font-semibold sm:table-cell"
                >
                  ซื้อต่อการดู
                </th>
              </tr>
            </thead>
            <tbody>
              @for (row of shown(); track row.productId) {
                <tr class="border-b border-border-subtle" data-testid="interest-row">
                  <td class="py-1.5">
                    <a [routerLink]="['/products', row.slug]" class="hover:underline">{{
                      row.name
                    }}</a>
                  </td>
                  <td class="py-1.5 pl-3 text-right">{{ count(row.views) }}</td>
                  <td class="py-1.5 pl-3 text-right">{{ count(row.carted) }}</td>
                  <td class="py-1.5 pl-3 text-right">{{ count(row.bought) }}</td>
                  <td class="hidden py-1.5 pl-3 text-right sm:table-cell">
                    {{ share(row.bought, row.views) }}
                  </td>
                </tr>
              } @empty {
                <tr>
                  <td i18n colspan="5" class="py-3 text-center text-ink-muted">
                    สินค้าที่มีคนดูขายได้ทุกอย่าง
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      } @else {
        <p i18n class="text-ink-muted">ยังไม่มีคนดูสินค้าในช่วงนี้</p>
      }
      <p i18n class="text-xs text-ink-muted">
        แสดงสินค้าที่มีคนดูมากที่สุดไม่เกิน 50 อย่าง นับการดูครั้งเดียวต่อสินค้าต่อการเข้าชม ไม่นับคนของร้าน และไม่เก็บว่าใครดู
        ส่วน "ซื้อ" คือจำนวนคำสั่งซื้อที่มีสินค้านั้น
      </p>
    } @else {
      <app-skeleton shape="lines" [count]="6" />
    }
  `,
})
export class ProductInterestComponent {
  readonly days = input.required<number>();

  readonly views = httpResource<ProductViews>(() => ({
    url: '/api/v1/seller/products/views',
    params: { days: this.days() },
  }));
  readonly interest = httpResource<ShopInterest>(() =>
    this.views.hasValue()
      ? {
          url: '/api/v1/seller/orders/interest',
          params: {
            days: this.days(),
            productIds: this.views.value().products.map((product) => product.productId),
          },
        }
      : undefined,
  );
  readonly rows = computed(() => {
    if (!this.views.hasValue() || !this.interest.hasValue()) {
      return [];
    }
    const byId = new Map(this.interest.value().products.map((item) => [item.productId, item]));
    return this.views
      .value()
      .products.map((product) => ({ ...NO_INTEREST, ...byId.get(product.productId), ...product }));
  });
  readonly onlyUnsold = signal(false);
  readonly shown = computed(() =>
    this.onlyUnsold() ? this.rows().filter((row) => row.bought === 0) : this.rows(),
  );
  readonly message = problemMessage;

  count(value: number): string {
    return value.toLocaleString('en-US');
  }

  /** Nothing to say without views, or when things were bought before views were counted. */
  share(part: number, views: number): string {
    return views === 0 || part > views ? '–' : `${Math.round((part / views) * 1000) / 10}%`;
  }
}
