import { DOCUMENT, isPlatformBrowser } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { computed, DestroyRef, inject, Injectable, PLATFORM_ID } from '@angular/core';
import { AuthStore } from './auth/auth.store';
import { LiveUpdates } from './live-updates';

const REFRESH_EVERY_MS = 60_000;

/** How many notifications are waiting. Without live updates it asks every minute while the user looks at the page. */
@Injectable({ providedIn: 'root' })
export class NotificationStore {
  private readonly auth = inject(AuthStore);
  private readonly live = inject(LiveUpdates);
  private readonly document = inject(DOCUMENT);
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));

  private readonly count = httpResource<{ readonly unread: number }>(() =>
    this.isBrowser && this.auth.isAuthenticated()
      ? '/api/v1/notifications/unread-count'
      : undefined,
  );
  readonly unread = computed(() => (this.count.hasValue() ? this.count.value().unread : 0));

  constructor() {
    if (this.isBrowser) {
      const timer = setInterval(() => {
        if (this.document.visibilityState === 'visible' && !this.live.connected()) {
          this.refresh();
        }
      }, REFRESH_EVERY_MS);
      inject(DestroyRef).onDestroy(() => clearInterval(timer));
      this.live.listen((event) => {
        if (event?.kind !== 'chat') {
          this.refresh();
        }
      });
    }
  }

  refresh(): void {
    this.count.reload();
  }
}
