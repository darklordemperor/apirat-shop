import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { AuthStore } from './auth/auth.store';
import { LiveEvent, LiveUpdates } from './live-updates';

class FakeEventSource extends EventTarget {
  static readonly CLOSED = 2;
  static opened: FakeEventSource[] = [];
  readyState = 1;
  onopen?: () => void;
  onerror?: () => void;

  constructor(readonly url: string) {
    super();
    FakeEventSource.opened.push(this);
  }

  close(): void {
    this.readyState = FakeEventSource.CLOSED;
  }
}

describe('LiveUpdates', () => {
  beforeEach(() => {
    FakeEventSource.opened = [];
    vi.stubGlobal('EventSource', FakeEventSource);
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('is connected while a user is signed in, and tries again after a refusal', () => {
    const live = TestBed.inject(LiveUpdates);
    const auth = TestBed.inject(AuthStore);
    const events: LiveEvent[] = [];
    TestBed.runInInjectionContext(() => live.listen((event) => events.push(event)));
    TestBed.tick();
    expect(FakeEventSource.opened).toHaveLength(0);

    auth.setSessionForTest({
      authenticated: true,
      user: { username: 'c', roles: ['CUSTOMER'] } as never,
    });
    TestBed.tick();
    const [first] = FakeEventSource.opened;
    first.onopen!();
    first.dispatchEvent(new MessageEvent('chat', { data: '{"shopId":"s","conversationId":"c"}' }));
    expect(live.connected()).toBe(true);
    expect(events).toEqual([null, { kind: 'chat', shopId: 's', conversationId: 'c' }]);

    first.close();
    first.onerror!();
    expect(live.connected()).toBe(false);
    vi.advanceTimersByTime(30_000);
    TestBed.tick();
    expect(FakeEventSource.opened).toHaveLength(2);

    auth.setSessionForTest({ authenticated: false, user: null });
    TestBed.tick();
    expect(FakeEventSource.opened[1].readyState).toBe(FakeEventSource.CLOSED);
  });
});
