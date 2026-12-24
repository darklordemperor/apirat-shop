import { isPlatformBrowser } from '@angular/common';
import { inject, Injectable, PLATFORM_ID, signal } from '@angular/core';

const KEY = 'recently-viewed';
/** One more than a page shows, because the product of the page itself is left out. */
const KEPT = 13;

/** Which products somebody looked at, latest first. Only this browser remembers them. */
@Injectable({ providedIn: 'root' })
export class RecentlyViewed {
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  private readonly idsState = signal(this.read());
  readonly ids = this.idsState.asReadonly();

  add(productId: string): void {
    // Read again: another tab may have added some
    const ids = [productId, ...this.read().filter((id) => id !== productId)].slice(0, KEPT);
    this.idsState.set(ids);
    this.write(() => localStorage.setItem(KEY, JSON.stringify(ids)));
  }

  /** Also on logout: the next user must not see them. */
  clear(): void {
    this.idsState.set([]);
    this.write(() => localStorage.removeItem(KEY));
  }

  private read(): readonly string[] {
    if (!this.isBrowser) {
      return [];
    }
    try {
      const ids: unknown = JSON.parse(localStorage.getItem(KEY) ?? '[]');
      return Array.isArray(ids) ? ids.filter((id) => typeof id === 'string') : [];
    } catch {
      return [];
    }
  }

  private write(change: () => void): void {
    if (this.isBrowser) {
      try {
        change();
      } catch {
        // Browsers can forbid it. Then the list lasts until the tab is closed
      }
    }
  }
}
