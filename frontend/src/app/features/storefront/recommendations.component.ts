import { isPlatformBrowser } from '@angular/common';
import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  PLATFORM_ID,
} from '@angular/core';
import { ProductCard } from '../../core/api/api.models';
import { AuthStore } from '../../core/auth/auth.store';
import { ProductStripComponent } from './product-strip.component';

/** Like the product with this id, or without one for the customer. Nothing when there is nothing to recommend. */
@Component({
  selector: 'app-recommendations',
  imports: [ProductStripComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block empty:hidden' },
  template: `
    @if (products.hasValue() && products.value().length > 0) {
      <section class="panel" data-testid="recommendations">
        <h2 class="mb-3 text-lg font-bold">
          @if (productId()) {
            <ng-container i18n>คุณอาจชอบสินค้าเหล่านี้</ng-container>
          } @else {
            <ng-container i18n>แนะนำสำหรับคุณ</ng-container>
          }
        </h2>
        <app-product-strip [products]="products.value()" />
      </section>
    }
  `,
})
export class RecommendationsComponent {
  readonly productId = input<string>();
  private readonly auth = inject(AuthStore);
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  private readonly ofCustomer = computed(() => this.isBrowser && this.auth.isCustomer());

  /** An error hides it, like nothing to recommend. */
  readonly products = httpResource<readonly ProductCard[]>(() => {
    const productId = this.productId();
    if (productId) {
      return `/api/v1/products/${productId}/recommendations`;
    }
    return this.ofCustomer() ? '/api/v1/recommendations' : undefined;
  });
}
