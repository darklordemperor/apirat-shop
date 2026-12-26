import { isPlatformBrowser } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { computed, inject, Injectable, PLATFORM_ID, signal } from '@angular/core';
import { CollectedCoupon, Coupon } from './api/api.models';
import { problemMessage } from './api/problem';
import { ShopApi } from './api/shop-api';
import { AuthStore } from './auth/auth.store';

/** The coupons that the customer put aside to use later. */
@Injectable({ providedIn: 'root' })
export class CollectedCouponsStore {
  private readonly api = inject(ShopApi);
  private readonly auth = inject(AuthStore);
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));

  readonly saved = httpResource<readonly CollectedCoupon[]>(() =>
    this.isBrowser && this.auth.isCustomer() ? '/api/v1/coupons/collected' : undefined,
  );
  /** Undefined until it is known. */
  readonly coupons = computed(() => (this.saved.hasValue() ? this.saved.value() : undefined));
  readonly error = signal('');

  has(id: string): boolean {
    return this.coupons()?.some(({ coupon }) => coupon.id === id) ?? false;
  }

  /** Shows the change at once and takes it back when it could not be saved. */
  async set(coupon: Coupon, collected: boolean): Promise<void> {
    if (!this.auth.initialized()) {
      await this.auth.ensureLoaded();
    }
    if (!this.auth.isAuthenticated()) {
      this.auth.loginWithKeycloak();
      return;
    }
    const before = this.coupons() ?? [];
    const others = before.filter((entry) => entry.coupon.id !== coupon.id);
    this.saved.set(collected ? [...others, { coupon, rejection: null }] : others);
    this.error.set('');
    try {
      await this.api.setCouponCollected(coupon.id, collected);
    } catch (error) {
      this.saved.set(before);
      this.error.set(problemMessage(error));
    }
  }
}
