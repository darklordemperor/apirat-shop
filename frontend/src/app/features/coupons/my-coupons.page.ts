import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Coupon } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { CollectedCouponsStore } from '../../core/collected-coupons.store';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { CouponOffersComponent } from './coupon-offers.component';
import { COUPON_REJECTION_LABELS, describeCoupon } from './coupon-text';

@Component({
  selector: 'app-my-coupons-page',
  imports: [CouponOffersComponent, DatePipe, RouterLink, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-6">
      <div class="space-y-3">
        <h1 i18n class="text-xl font-bold text-ink-primary">คูปองของฉัน</h1>
        @if (collected.coupons(); as mine) {
          <ul class="grid gap-3 text-sm sm:grid-cols-2 lg:grid-cols-3" data-testid="my-coupons">
            @for (entry of mine; track entry.coupon.id) {
              <li class="panel flex flex-col gap-2">
                <div class="flex items-start justify-between gap-2">
                  <p class="font-semibold break-all text-ink-primary">{{ entry.coupon.code }}</p>
                  <button
                    i18n
                    type="button"
                    class="shrink-0 font-medium text-danger hover:underline"
                    ariaLabel="เอาออก: {{ entry.coupon.code }}"
                    i18n-ariaLabel
                    (click)="collected.set(entry.coupon, false)"
                  >
                    เอาออก
                  </button>
                </div>
                <p class="text-ink-muted">{{ describe(entry.coupon) }}</p>
                <p i18n class="text-xs text-ink-muted">
                  หมดอายุ {{ entry.coupon.expiresAt | date: 'd MMM yyyy HH:mm' }}
                </p>
                @if (entry.rejection; as reason) {
                  <p class="font-medium text-danger">{{ reasons[reason] }}</p>
                } @else {
                  <a
                    i18n
                    class="mt-auto font-semibold text-brand-primary hover:underline"
                    routerLink="/cart"
                  >
                    ไปใช้ในตะกร้า
                  </a>
                }
              </li>
            } @empty {
              <li i18n class="panel text-ink-muted sm:col-span-2 lg:col-span-3">
                ยังไม่มีคูปองที่เก็บไว้ กดเก็บได้จากหน้าร้าน หน้าสินค้า หรือรายการด้านล่าง
              </li>
            }
          </ul>
        } @else if (collected.saved.error()) {
          <div class="panel text-sm" role="alert">
            <p class="text-danger">{{ message(collected.saved.error()) }}</p>
            <div class="mt-3">
              <app-shop-button i18n variant="secondary" (pressed)="collected.saved.reload()">
                ลองใหม่
              </app-shop-button>
            </div>
          </div>
        } @else {
          <app-skeleton class="panel" shape="lines" [count]="4" />
        }
      </div>
      <app-coupon-offers heading="คูปองจาก Apirat Shop" i18n-heading />
    </section>
  `,
})
export class MyCouponsPageComponent {
  protected readonly collected = inject(CollectedCouponsStore);
  readonly describe: (coupon: Coupon) => string = describeCoupon;
  readonly reasons = COUPON_REJECTION_LABELS;
  readonly message = problemMessage;
}
