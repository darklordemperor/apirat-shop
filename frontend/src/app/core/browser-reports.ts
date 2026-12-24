import { DOCUMENT, isPlatformBrowser } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  ErrorHandler,
  inject,
  Injectable,
  Injector,
  PLATFORM_ID,
  REQUEST_CONTEXT,
} from '@angular/core';
import { ActivatedRouteSnapshot, NavigationEnd, Router } from '@angular/router';
import { filter, firstValueFrom } from 'rxjs';

const URL = '/api/v1/browser-reports';
const SEND_AFTER_MS = 2_000;
/** A page that fails again and again says so often enough. */
const MAX_FAILURES = 10;

export interface Failure {
  readonly page: string;
  readonly message: string;
  readonly stack: string;
}

interface Vital {
  readonly name: string;
  readonly value: number;
}

/**
 * Tells the shop about errors of scripts and how long pages take, as people see it: nothing about who they are, and
 * the path of the route instead of the address.
 */
@Injectable({ providedIn: 'root' })
export class BrowserReports {
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  private readonly document = inject(DOCUMENT);
  // The router reports its errors here too, so it cannot be asked for at the start
  private readonly injector = inject(Injector);

  /** Only while the server renders a page: server.ts sends it, as this ends with the page. */
  private readonly server = inject(REQUEST_CONTEXT, { optional: true }) as {
    readonly reportFailure?: (failure: Failure) => void;
  } | null;

  private readonly known = new Set<string>();
  private failures: Failure[] = [];
  private vitals: Vital[] = [];
  private landingPage = 'other';
  private timer: ReturnType<typeof setTimeout> | undefined;

  /** Once, when the website starts. The measuring is loaded afterwards, and still knows what happened before. */
  async start(): Promise<void> {
    if (!this.isBrowser) {
      return;
    }
    this.document.addEventListener('visibilitychange', () => {
      if (this.document.visibilityState === 'hidden') {
        this.send();
      }
    });
    const router = this.injector.get(Router);
    const landed = router.routerState.snapshot.root.firstChild
      ? undefined
      : firstValueFrom(router.events.pipe(filter((event) => event instanceof NavigationEnd)));
    try {
      if (!this.token()) {
        // Now, because there is no time for it when the page is closed
        await (await fetch('/api/v1/auth/csrf')).text();
      }
      await landed;
      const { onCLS, onFCP, onINP, onLCP, onTTFB } = await import('web-vitals');
      this.landingPage = this.page();
      for (const measure of [onCLS, onFCP, onINP, onLCP, onTTFB]) {
        measure(({ name, value }) => this.addVital({ name, value }));
      }
    } catch {
      // Without them everything works as well
    }
  }

  addFailure(error: unknown): void {
    // The shop knows about its own answers
    if (error instanceof HttpErrorResponse) {
      return;
    }
    const { message, stack } = error instanceof Error ? error : new Error(String(error));
    if (this.known.has(message) || this.known.size >= MAX_FAILURES) {
      return;
    }
    this.known.add(message);
    const failure = {
      page: this.page(),
      message: withoutQueries(message),
      stack: withoutQueries(stack ?? ''),
    };
    if (this.isBrowser) {
      this.failures.push(failure);
      this.sendSoon();
    } else {
      this.server?.reportFailure?.(failure);
    }
  }

  private addVital(vital: Vital): void {
    this.vitals.push(vital);
    if (this.document.visibilityState === 'hidden') {
      // The last ones are known only now, and there may be no later. Together, as each arrives on its own
      queueMicrotask(() => this.send());
    } else {
      this.sendSoon();
    }
  }

  private sendSoon(): void {
    this.timer ??= setTimeout(() => this.send(), SEND_AFTER_MS);
  }

  private send(): void {
    clearTimeout(this.timer);
    this.timer = undefined;
    if (this.failures.length === 0 && this.vitals.length === 0) {
      return;
    }
    const body = JSON.stringify({
      page: this.landingPage,
      failures: this.failures,
      vitals: this.vitals,
    });
    this.failures = [];
    this.vitals = [];
    // Not HttpClient: this one still arrives when the page is closed
    fetch(URL, {
      method: 'POST',
      keepalive: true,
      headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': this.token() },
      body,
    })
      // The browser keeps the connection until the answer is read
      .then((answer) => answer.text())
      .catch(() => undefined);
  }

  private token(): string {
    return /(?:^|;\s*)XSRF-TOKEN=([^;]+)/.exec(this.document.cookie)?.[1] ?? '';
  }

  /** Such as `products/:slug`. */
  private page(): string {
    let route: ActivatedRouteSnapshot | null = this.injector.get(Router).routerState.snapshot.root;
    const path: string[] = [];
    if (!route.firstChild) {
      // Before the first page is known
      return 'other';
    }
    while (route) {
      path.push(route.routeConfig?.path ?? '');
      route = route.firstChild;
    }
    return path.filter(Boolean).join('/').replace('**', 'not-found').toLowerCase() || 'home';
  }
}

/** Addresses in it may say what somebody searched for. */
function withoutQueries(text: string): string {
  return text.replaceAll(/\?[^\s:)'"]*/g, '');
}

/** Angular gives it everything that nobody caught, in the browser and while the server renders a page. */
@Injectable()
export class ReportingErrorHandler extends ErrorHandler {
  private readonly reports = inject(BrowserReports);

  override handleError(error: unknown): void {
    super.handleError(error);
    this.reports.addFailure(error);
  }
}
