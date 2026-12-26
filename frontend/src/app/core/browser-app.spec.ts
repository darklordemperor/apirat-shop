import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { ShopApi } from './api/shop-api';
import { BrowserApp, endPush } from './browser-app';

describe('BrowserApp', () => {
  const savePushSubscription = vi.fn().mockResolvedValue(undefined);
  const unsubscribe = vi.fn().mockImplementation(async () => (current = null));
  const requestPermission = vi.fn();
  let current: object | null;
  let app: BrowserApp;

  beforeEach(() => {
    current = null;
    const subscribe = async ({ applicationServerKey }: { applicationServerKey: string }) =>
      (current = {
        endpoint: 'https://push/' + applicationServerKey,
        toJSON: () => ({ endpoint: 'https://push/' + applicationServerKey }),
        unsubscribe,
      });
    const registration = {
      pushManager: { subscribe, getSubscription: () => Promise.resolve(current) },
    };
    vi.stubGlobal('PushManager', class {});
    vi.stubGlobal('Notification', { permission: 'default', requestPermission });
    Object.defineProperty(navigator, 'serviceWorker', {
      configurable: true,
      value: {
        register: () => Promise.resolve(registration),
        getRegistration: () => Promise.resolve(registration),
        ready: Promise.resolve(registration),
      },
    });
    TestBed.configureTestingModule({
      providers: [{ provide: ShopApi, useValue: { savePushSubscription } }],
    });
    app = TestBed.inject(BrowserApp);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.clearAllMocks();
    Reflect.deleteProperty(navigator, 'serviceWorker');
  });

  it('subscribes only with permission, and replaces an older subscription', async () => {
    requestPermission.mockResolvedValue('denied');
    expect(await app.turnPushOn('k1')).toBe(false);
    expect(savePushSubscription).not.toHaveBeenCalled();

    requestPermission.mockResolvedValue('granted');
    expect(await app.turnPushOn('k1')).toBe(true);
    expect(await app.turnPushOn('k2')).toBe(true);
    expect(unsubscribe).toHaveBeenCalledTimes(1);
    expect(savePushSubscription.mock.calls).toEqual([
      [{ endpoint: 'https://push/k1' }, 'th'],
      [{ endpoint: 'https://push/k2' }, 'th'],
    ]);
  });

  it('is only on when the subscription is one of this user', async () => {
    requestPermission.mockResolvedValue('granted');
    expect(await app.pushState(['https://push/k1'])).toBe('off');
    await app.turnPushOn('k1');
    expect(await app.pushState(['https://push/k1'])).toBe('on');
    expect(await app.pushState([])).toBe('off');
    await endPush();
    expect(await app.pushState(['https://push/k1'])).toBe('off');

    vi.stubGlobal('Notification', { permission: 'denied' });
    expect(await app.pushState([])).toBe('blocked');
    Reflect.deleteProperty(navigator, 'serviceWorker');
    expect(await app.pushState([])).toBe('unsupported');
    await endPush();
  });

  it('keeps the question of the browser until somebody wants to install', async () => {
    app.start();
    const question = Object.assign(new Event('beforeinstallprompt', { cancelable: true }), {
      prompt: vi.fn().mockResolvedValue({ outcome: 'accepted' }),
    });
    window.dispatchEvent(question);
    expect(question.defaultPrevented).toBe(true);
    expect(app.canInstall()).toBe(true);
    await app.install();
    expect(question.prompt).toHaveBeenCalledOnce();
    expect(app.canInstall()).toBe(false);
  });
});
