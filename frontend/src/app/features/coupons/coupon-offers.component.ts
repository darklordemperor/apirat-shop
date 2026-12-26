import { DatePipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { Coupon } from '../../core/api/api.models';
import { CollectedCouponsStore } from '../../core/collected-coupons.store';
import { describeCoupon } from './coupon-text';

/** Coupons that everybody can put aside: of a shop, or of the platform without one. Shows nothing when there are none. */
@Component({
  selector: 'app-coupon-offers',
  imports: [DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block empty:hidden' },
  template: `
    @if (offers.hasValue() && offers.value().length > 0) {
      <section class="space-y-2" data-testid="coupon-offers">
        <h2 class="font-bold text-ink-primary">{{ heading() }}</h2>
        <ul class="flex gap-3 scroll-row pb-1 text-sm">
          @for (coupon of offers.value(); track coupon.id) {
            <li
              class="flex w-72 max-w-[85%] shrink-0 items-center justify-between gap-3 rounded-xl border border-dashed border-brand-primary bg-surface-card p-3"
            >
              <div class="min-w-0">
                <p class="truncate font-semibold text-ink-primary">{{ coupon.code }}</p>
                <p class="text-ink-muted">{{ describe(coupon) }}</p>
                <p i18n class="text-xs text-ink-muted">
                  หมดอายุ {{ coupon.expiresAt | date: 'd MMM yyyy HH:mm' }}
                </p>
              </div>
              @if (collected.has(coupon.id)) {
                <span i18n class="shrink-0 font-semibold text-ink-muted">เก็บแล้ว</span>
              } @else {
                <button
                  i18n
                  type="button"
                  class="shrink-0 rounded-xl border border-brand-primary px-3 py-1.5 font-semibold text-brand-primary"
                  ariaLabel="เก็บ: {{ coupon.code }}"
                  i18n-ariaLabel
                  (click)="collected.set(coupon, true)"
                >
                  เก็บ
                </button>
              }
            </li>
          }
        </ul>
        @if (collected.error()) {
          <p class="text-sm text-danger" role="alert">{{ collected.error() }}</p>
        }
      </section>
    }
  `,
})
export class CouponOffersComponent {
  readonly shopId = input<string>();
  readonly heading = input.required<string>();

  protected readonly collected = inject(CollectedCouponsStore);
  readonly describe: (coupon: Coupon) => string = describeCoupon;
  readonly offers = httpResource<readonly Coupon[]>(() => {
    const shopId = this.shopId();
    return { url: '/api/v1/coupons/offers', ...(shopId && { params: { shopId } }) };
  });
}
