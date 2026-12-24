import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CheckoutPreview } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';
import { describeHint } from '../coupons/bundle-text';

/** What the order costs, and how it would cost less. */
@Component({
  selector: 'app-cart-totals',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    <dl class="grid grid-cols-2 gap-1 border-t border-border-subtle pt-3">
      <dt i18n class="text-ink-muted">สินค้า {{ count() }} รายการ</dt>
      <dd class="text-right">{{ price(merchandiseBeforeBundles()) }}</dd>
      <dt class="text-ink-muted">
        <ng-container i18n>ค่าจัดส่ง</ng-container>
        @if (toBangkok()) {
          <ng-container i18n>(กรุงเทพฯ)</ng-container>
        }
      </dt>
      <dd class="text-right" data-testid="shipping-total">
        {{ quote() ? price(quote()!.shippingTotal) : '–' }}
      </dd>
      @if (quote(); as quote) {
        @for (bundle of quote.bundles; track bundle.bundleId) {
          <dt class="text-ink-muted" data-testid="applied-bundle">
            <ng-container i18n>โปรโมชัน: {{ bundle.name }}</ng-container>
          </dt>
          <dd class="text-right">
            <span class="discount">−{{ price(bundle.discount) }}</span>
          </dd>
        }
        @if (quote.productDiscount > 0) {
          <dt i18n class="text-ink-muted">ส่วนลดสินค้า</dt>
          <dd class="text-right">
            <span class="discount">−{{ price(quote.productDiscount) }}</span>
          </dd>
        }
        @if (quote.shippingDiscount > 0) {
          <dt i18n class="text-ink-muted">ส่วนลดค่าส่ง</dt>
          <dd class="text-right">
            <span class="discount">−{{ price(quote.shippingDiscount) }}</span>
          </dd>
        }
        @if (quote.pointsDiscount > 0) {
          <dt i18n class="text-ink-muted">ใช้แต้ม</dt>
          <dd class="text-right">
            <span class="discount">−{{ price(quote.pointsDiscount) }}</span>
          </dd>
        }
      }
      <dt i18n class="font-bold">รวมทั้งหมด</dt>
      <dd data-testid="cart-total" class="text-right text-lg font-bold text-brand-primary">
        {{ price(quote()?.grandTotal ?? merchandise()) }}
      </dd>
    </dl>
    @if (quote()?.bundleHints?.length) {
      <ul class="space-y-1 text-xs" data-testid="bundle-hints">
        @for (hint of quote()!.bundleHints; track $index) {
          <li>
            <a
              [routerLink]="['/shops', hint.shopId]"
              class="font-medium text-brand-primary hover:underline"
              >{{ describeHint(hint) }}</a
            >
          </li>
        }
      </ul>
    }
  `,
})
export class CartTotalsComponent {
  readonly quote = input.required<CheckoutPreview | undefined>();
  /** How many different products are selected. */
  readonly count = input.required<number>();
  /** What they cost by the prices in the cart, until there is a quote. */
  readonly merchandise = input.required<number>();
  /** Without a postal code the fee is the one for Bangkok. */
  readonly toBangkok = input.required<boolean>();

  /** The total of order-service no longer has what the promotions took off; the page shows that below it. */
  readonly merchandiseBeforeBundles = computed(() => {
    const quote = this.quote();
    return quote
      ? quote.bundles.reduce((sum, bundle) => sum + bundle.discount, quote.merchandiseTotal)
      : this.merchandise();
  });

  readonly price = formatPrice;
  readonly describeHint = describeHint;
}
