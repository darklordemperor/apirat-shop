import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Bundle, ProductDetail } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { describeBundle } from '../coupons/bundle-text';

/** Another product of a set. Nothing when it can no longer be bought. */
@Component({
  selector: 'app-bundle-partner',
  imports: [ProductImageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block empty:hidden' },
  template: `
    @if (product.hasValue()) {
      @let item = product.value();
      <a [routerLink]="['/products', item.slug]" class="flex items-center gap-2 hover:underline">
        <app-product-image class="w-10 text-base" name="" [url]="item.imageUrl" />
        <span class="min-w-0 flex-1 truncate">{{ item.name }}</span>
        <span class="font-semibold text-brand-primary">{{ price(cheapest()) }}</span>
      </a>
    }
  `,
})
export class BundlePartnerComponent {
  readonly productId = input.required<string>();
  readonly product = httpResource<ProductDetail>(() => `/api/v1/products/${this.productId()}`);
  readonly cheapest = computed(() =>
    Math.min(...(this.product.value()?.variants ?? []).map((variant) => variant.price)),
  );
  readonly price = formatPrice;
}

/** What the shop takes off when this product is bought together with more. Nothing without such a promotion. */
@Component({
  selector: 'app-product-bundles',
  imports: [BundlePartnerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block empty:hidden' },
  template: `
    @if (bundles.hasValue() && bundles.value().length > 0) {
      <section
        class="space-y-3 rounded-xl border border-dashed border-brand-primary p-3 text-sm"
        data-testid="bundles"
        aria-label="โปรโมชันของร้าน"
        i18n-aria-label
      >
        @for (bundle of bundles.value(); track bundle.id) {
          <div class="space-y-2">
            <p>
              <span class="discount mr-1 font-semibold">{{ describe(bundle) }}</span>
              {{ bundle.name }}
              @if (bundle.kind === 'QUANTITY') {
                <span class="text-ink-muted">
                  @if (bundle.productIds.length === 0) {
                    <ng-container i18n>· รวมสินค้าทุกอย่างในร้าน</ng-container>
                  } @else if (bundle.productIds.length > 1) {
                    <ng-container i18n
                      >· รวมกับสินค้าอื่นที่ร่วมรายการอีก
                      {{ bundle.productIds.length - 1 }} อย่าง</ng-container
                    >
                  }
                </span>
              }
            </p>
            @if (bundle.kind === 'SET') {
              <p i18n class="text-ink-muted">ซื้อพร้อมกับ</p>
              @for (id of partners(bundle); track id) {
                <app-bundle-partner [productId]="id" />
              }
            }
          </div>
        }
      </section>
    }
  `,
})
export class ProductBundlesComponent {
  readonly shopId = input.required<string>();
  readonly productId = input.required<string>();

  /** An error only hides them; the cart applies them anyway. */
  readonly bundles = httpResource<readonly Bundle[]>(() => ({
    url: '/api/v1/bundles',
    params: { shopId: this.shopId(), productId: this.productId() },
  }));
  readonly describe = describeBundle;

  partners(bundle: Bundle): readonly string[] {
    return bundle.productIds.filter((id) => id !== this.productId());
  }
}
