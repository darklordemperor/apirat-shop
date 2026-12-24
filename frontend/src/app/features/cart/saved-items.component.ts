import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Cart, CartItem } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { RegularPriceComponent } from '../../shared/ui/regular-price.component';

/** What the customer took out of the cart to buy it another time, with the prices of today. */
@Component({
  selector: 'app-saved-items',
  imports: [ProductImageComponent, RegularPriceComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="panel" aria-labelledby="saved-items-title">
      <h2 i18n id="saved-items-title" class="font-bold">เก็บไว้ซื้อทีหลัง ({{ items().length }})</h2>
      <ul>
        @for (item of items(); track item.variantId) {
          <li
            class="mt-3 flex items-start gap-3 border-t border-border-subtle pt-3 text-sm"
            data-testid="saved-item"
          >
            <app-product-image
              class="w-16 shrink-0 text-2xl"
              [name]="item.productName"
              [url]="item.imageUrl"
              [lazy]="true"
            />
            <div class="min-w-0 flex-1">
              <a
                [routerLink]="['/products', item.productSlug]"
                class="font-semibold hover:underline"
              >
                {{ item.productName }}
              </a>
              @if (item.optionLabel) {
                <p class="text-xs text-ink-muted">{{ item.optionLabel }}</p>
              }
              <p i18n class="text-xs text-ink-muted">จำนวน {{ item.quantity }}</p>
              @if (!item.sellable) {
                <p i18n class="text-xs font-semibold text-danger">สินค้านี้หยุดขายแล้ว</p>
              } @else if (item.available === 0) {
                <p i18n class="text-xs font-semibold text-danger">สินค้าหมด</p>
              }
              <div class="mt-2 flex flex-wrap items-center gap-3">
                <button
                  i18n
                  type="button"
                  class="font-medium text-brand-primary hover:underline"
                  i18n-ariaLabel
                  ariaLabel="ย้ายกลับไปตะกร้า: {{ item.productName }}"
                  [disabled]="busy()"
                  (click)="putBack.emit(item)"
                >
                  ย้ายกลับไปตะกร้า
                </button>
                <button
                  i18n
                  type="button"
                  class="font-medium text-danger hover:underline"
                  i18n-ariaLabel
                  ariaLabel="ลบ: {{ item.productName }}"
                  [disabled]="busy()"
                  (click)="removed.emit(item)"
                >
                  ลบ
                </button>
              </div>
            </div>
            <p class="text-right font-semibold text-brand-primary">
              {{ price(item.unitPrice) }}
              @if (item.regularPrice; as regular) {
                <app-regular-price class="block text-xs font-normal" [amount]="regular" />
              }
            </p>
          </li>
        }
      </ul>
    </section>
  `,
})
export class SavedItemsComponent {
  readonly saved = input.required<Cart>();
  readonly busy = input.required<boolean>();
  readonly putBack = output<CartItem>();
  readonly removed = output<CartItem>();

  readonly items = computed(() => this.saved().shops.flatMap((shop) => shop.items));
  readonly price = formatPrice;
}
