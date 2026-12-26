import { isPlatformBrowser } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { computed, inject, Injectable, PLATFORM_ID, signal } from '@angular/core';
import { problemMessage } from './api/problem';
import { ShopApi } from './api/shop-api';
import { AuthStore } from './auth/auth.store';

/** Which products the customer marked with a heart. */
@Injectable({ providedIn: 'root' })
export class WishlistStore {
  private readonly api = inject(ShopApi);
  private readonly auth = inject(AuthStore);
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));

  private readonly saved = httpResource<readonly string[]>(() =>
    this.isBrowser && this.auth.isCustomer() ? '/api/v1/wishlist/product-ids' : undefined,
  );
  private readonly productIds = computed(
    () => new Set(this.saved.hasValue() ? this.saved.value() : []),
  );
  readonly error = signal('');

  has(productId: string): boolean {
    return this.productIds().has(productId);
  }

  /** Shows the change at once and takes it back when it could not be saved. */
  async toggle(productId: string): Promise<void> {
    if (!this.auth.initialized()) {
      await this.auth.ensureLoaded();
    }
    if (!this.auth.isAuthenticated()) {
      this.auth.loginWithKeycloak();
      return;
    }
    const wished = !this.has(productId);
    this.set(productId, wished);
    this.error.set('');
    try {
      await this.api.setWished(productId, wished);
    } catch (error) {
      this.set(productId, !wished);
      this.error.set(problemMessage(error));
    }
  }

  private set(productId: string, wished: boolean): void {
    const others = [...this.productIds()].filter((id) => id !== productId);
    this.saved.set(wished ? [...others, productId] : others);
  }
}
