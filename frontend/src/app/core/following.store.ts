import { isPlatformBrowser } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { computed, inject, Injectable, PLATFORM_ID, signal } from '@angular/core';
import { FollowedShop } from './api/api.models';
import { problemMessage } from './api/problem';
import { ShopApi } from './api/shop-api';
import { AuthStore } from './auth/auth.store';

/** Which shops the customer follows. */
@Injectable({ providedIn: 'root' })
export class FollowingStore {
  private readonly api = inject(ShopApi);
  private readonly auth = inject(AuthStore);
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));

  private readonly saved = httpResource<readonly FollowedShop[]>(() =>
    this.isBrowser && this.auth.isCustomer() ? '/api/v1/followed-shops' : undefined,
  );
  /** Undefined until it is known. */
  readonly shops = computed(() => (this.saved.hasValue() ? this.saved.value() : undefined));
  readonly error = signal('');

  follows(shopId: string): boolean {
    return this.shops()?.some((shop) => shop.id === shopId) ?? false;
  }

  /** Shows the change at once and takes it back when it could not be saved. */
  async toggle(shop: FollowedShop): Promise<void> {
    if (!this.auth.initialized()) {
      await this.auth.ensureLoaded();
    }
    if (!this.auth.isAuthenticated()) {
      this.auth.loginWithKeycloak();
      return;
    }
    const followed = !this.follows(shop.id);
    this.set(shop, followed);
    this.error.set('');
    try {
      await this.api.setFollowed(shop.id, followed);
    } catch (error) {
      this.set(shop, !followed);
      this.error.set(problemMessage(error));
    }
  }

  private set(shop: FollowedShop, followed: boolean): void {
    const others = (this.shops() ?? []).filter(({ id }) => id !== shop.id);
    this.saved.set(followed ? [shop, ...others] : others);
  }
}
