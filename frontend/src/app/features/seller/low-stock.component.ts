import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { StockItem, VariantName } from '../../core/api/api.models';

const SHOWN_AT_FIRST = 5;

/** Shows nothing while there is nothing to restock; the product list works without it. */
@Component({
  selector: 'app-low-stock',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    @if (items().length > 0) {
      <section class="panel" aria-labelledby="low-stock-heading">
        <h2 i18n id="low-stock-heading" class="font-bold">สต็อกใกล้หมด ({{ items().length }})</h2>
        <ul class="mt-1 divide-y divide-border-subtle text-sm">
          @for (item of shown(); track item.variantId) {
            <li class="flex items-baseline justify-between gap-3 py-1.5">
              <a
                [routerLink]="['/seller/products', item.productId, 'stock']"
                class="min-w-0 hover:underline"
              >
                {{ item.productName }}
                @if (item.optionLabel) {
                  <span class="text-ink-muted">({{ item.optionLabel }})</span>
                }
              </a>
              <span
                class="shrink-0"
                [class]="item.available === 0 ? 'font-semibold text-danger' : 'text-ink-muted'"
              >
                @if (item.available === 0) {
                  <ng-container i18n>สินค้าหมด</ng-container>
                } @else {
                  <ng-container i18n>เหลือ {{ item.available }} ชิ้น</ng-container>
                }
              </span>
            </li>
          }
        </ul>
        @if (shown().length < items().length) {
          <button
            i18n
            type="button"
            class="mt-2 text-sm font-medium text-brand-primary hover:underline"
            (click)="all.set(true)"
          >
            ดูทั้งหมด
          </button>
        }
      </section>
    }
  `,
})
export class LowStockComponent {
  private readonly stock = httpResource<readonly StockItem[]>(
    () => '/api/v1/seller/inventory/low-stock',
  );
  /** Only products that are still for sale have a name here. */
  private readonly names = httpResource<readonly VariantName[]>(() => {
    const ids = this.stock.hasValue() ? this.stock.value().map((item) => item.variantId) : [];
    return ids.length > 0
      ? { url: '/api/v1/seller/products/variants', params: { ids } }
      : undefined;
  });
  /** Whether there is something to restock is decided, also when the answer is an error. */
  readonly known = computed(() => !this.stock.isLoading() && !this.names.isLoading());
  readonly items = computed(() => {
    if (!this.stock.hasValue() || !this.names.hasValue()) {
      return [];
    }
    const available = new Map(this.stock.value().map((item) => [item.variantId, item.available]));
    return this.names
      .value()
      .map((name) => ({ ...name, available: available.get(name.variantId) ?? 0 }))
      .sort((a, b) => a.available - b.available || a.productName.localeCompare(b.productName));
  });
  readonly all = signal(false);
  readonly shown = computed(() =>
    this.all() ? this.items() : this.items().slice(0, SHOWN_AT_FIRST),
  );
}
