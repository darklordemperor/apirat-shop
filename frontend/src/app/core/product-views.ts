import { inject, Injectable } from '@angular/core';
import { ShopApi } from './api/shop-api';
import { AuthStore } from './auth/auth.store';

const SEEN = 'seen-products';

/** Tells catalog-service, without saying who it is, that somebody looks at a product. Only in the browser. */
@Injectable({ providedIn: 'root' })
export class ProductViewsService {
  private readonly api = inject(ShopApi);
  private readonly auth = inject(AuthStore);

  /** Once per tab and product. Those who work for a shop or for the platform do not count. */
  async record(productId: string): Promise<void> {
    try {
      await this.auth.ensureLoaded();
      if (this.auth.worksForShop() || this.auth.isAdmin()) {
        return;
      }
      const seen: string[] = JSON.parse(sessionStorage.getItem(SEEN) ?? '[]');
      if (!seen.includes(productId)) {
        await this.api.countView(productId);
        sessionStorage.setItem(SEEN, JSON.stringify([...seen, productId]));
      }
    } catch {
      // A view that is not counted is nothing a visitor has to know
    }
  }
}
