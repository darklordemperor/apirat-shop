import { DOCUMENT, isPlatformBrowser } from '@angular/common';
import {
  computed,
  DestroyRef,
  effect,
  inject,
  Injectable,
  PLATFORM_ID,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { fromEvent, Subject } from 'rxjs';
import { AuthStore } from './auth/auth.store';

const RETRY_AFTER_MS = 30_000;

/** Null when events may have been missed: then everything on the page can be out of date. */
export type LiveEvent =
  | { readonly kind: 'notification' }
  | { readonly kind: 'chat'; readonly shopId: string; readonly conversationId: string }
  | null;

/**
 * Tells pages at once that something changed. It is connected only while the user looks at the page: a browser allows
 * six connections to a site, and every tab would keep one.
 */
@Injectable({ providedIn: 'root' })
export class LiveUpdates {
  private readonly document = inject(DOCUMENT);
  private readonly auth = inject(AuthStore);
  private readonly possible =
    isPlatformBrowser(inject(PLATFORM_ID)) && typeof EventSource !== 'undefined';
  private readonly events = new Subject<LiveEvent>();
  private readonly visible = signal(this.document.visibilityState === 'visible');
  private readonly attempt = signal(0);
  private readonly wanted = computed(() => this.visible() && this.auth.isAuthenticated());

  /** While it is false, pages have to ask by themselves now and then. */
  readonly connected = signal(false);

  constructor() {
    if (!this.possible) {
      return;
    }
    fromEvent(this.document, 'visibilitychange')
      .pipe(takeUntilDestroyed())
      .subscribe(() => this.visible.set(this.document.visibilityState === 'visible'));
    effect((onCleanup) => {
      this.attempt();
      if (this.wanted()) {
        onCleanup(this.connect());
      }
    });
  }

  /** Until the caller is destroyed. */
  listen(listener: (event: LiveEvent) => void, destroyRef = inject(DestroyRef)): void {
    this.events.pipe(takeUntilDestroyed(destroyRef)).subscribe(listener);
  }

  private connect(): () => void {
    const source = new EventSource('/api/v1/live');
    let retry: ReturnType<typeof setTimeout> | undefined;
    source.onopen = () => {
      this.connected.set(true);
      this.events.next(null);
    };
    source.onerror = () => {
      this.connected.set(false);
      // The browser tries again by itself, but not after an answer like 401 or 502
      if (source.readyState === EventSource.CLOSED) {
        retry = setTimeout(() => this.attempt.update((count) => count + 1), RETRY_AFTER_MS);
      }
    };
    source.addEventListener('notification', () => this.events.next({ kind: 'notification' }));
    source.addEventListener('chat', (event) =>
      this.events.next({ kind: 'chat', ...JSON.parse(event.data) }),
    );
    return () => {
      clearTimeout(retry);
      source.close();
      this.connected.set(false);
    };
  }
}
