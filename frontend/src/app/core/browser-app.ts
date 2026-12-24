import { DOCUMENT, isPlatformBrowser } from '@angular/common';
import { inject, Injectable, isDevMode, PLATFORM_ID, signal } from '@angular/core';
import { ShopApi } from './api/shop-api';
import { LANGUAGE } from './language';

/** Also `off` when the browser has a subscription of somebody else, or one that the shop does not know any more. */
export type PushState = 'on' | 'off' | 'blocked' | 'unsupported';

/** What Chromium asks before it installs a website. Not part of the DOM types. */
interface InstallPrompt extends Event {
  prompt(): Promise<{ readonly outcome: 'accepted' | 'dismissed' }>;
}

/** The website as an app: installed, reachable without a page (public/sw.js), and with messages on the phone. */
@Injectable({ providedIn: 'root' })
export class BrowserApp {
  private readonly api = inject(ShopApi);
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  private readonly window = inject(DOCUMENT).defaultView;
  private installPrompt: InstallPrompt | null = null;

  readonly canInstall = signal(false);

  /** Once, when the website starts. */
  start(): void {
    if (!this.isBrowser || !this.window) {
      return;
    }
    this.window.addEventListener('beforeinstallprompt', (event) => {
      // The browser would show a bar of its own at once; we ask in the settings
      event.preventDefault();
      this.installPrompt = event as InstallPrompt;
      this.canInstall.set(true);
    });
    this.window.addEventListener('appinstalled', () => this.canInstall.set(false));
    if (!isDevMode() && 'serviceWorker' in navigator) {
      this.register().catch(() => {
        // Private windows of some browsers refuse. Everything but messages works without it
      });
    }
  }

  async install(): Promise<void> {
    const prompt = this.installPrompt;
    this.installPrompt = null;
    this.canInstall.set(false);
    await prompt?.prompt();
  }

  async pushState(knownEndpoints: readonly string[]): Promise<PushState> {
    if (
      !this.isBrowser ||
      !('serviceWorker' in navigator) ||
      !('PushManager' in window) ||
      !('Notification' in window)
    ) {
      return 'unsupported';
    }
    if (Notification.permission === 'denied') {
      return 'blocked';
    }
    const subscription = await currentSubscription();
    return subscription && knownEndpoints.includes(subscription.endpoint) ? 'on' : 'off';
  }

  /** Must come from a click, or browsers do not ask for the permission. False when the user says no. */
  async turnPushOn(publicKey: string): Promise<boolean> {
    if ((await Notification.requestPermission()) !== 'granted') {
      return false;
    }
    // One of somebody who used this browser before, or of an older key
    await endPush();
    await this.register();
    const { pushManager } = await navigator.serviceWorker.ready;
    const subscription = await pushManager.subscribe({
      userVisibleOnly: true,
      applicationServerKey: publicKey,
    });
    await this.api.savePushSubscription(subscription.toJSON(), LANGUAGE);
    return true;
  }

  private register(): Promise<ServiceWorkerRegistration> {
    return navigator.serviceWorker.register('/sw.js');
  }
}

/** The shop hears of it from the push service. Also on logout: the next user must not see these messages. */
export async function endPush(): Promise<void> {
  await (await currentSubscription())?.unsubscribe();
}

async function currentSubscription(): Promise<PushSubscription | null> {
  if (!('serviceWorker' in navigator)) {
    return null;
  }
  const registration = await navigator.serviceWorker.getRegistration();
  return (await registration?.pushManager?.getSubscription()) ?? null;
}
