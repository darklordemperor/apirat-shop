import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuthStore } from './auth/auth.store';
import { FollowingStore } from './following.store';

describe('FollowingStore', () => {
  it('follows at once, and not any more when it could not be saved', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    TestBed.inject(AuthStore).setSessionForTest({
      authenticated: true,
      user: { id: 'u1', username: 'c', displayName: 'C', email: 'c@x', roles: ['CUSTOMER'] },
    });
    const following = TestBed.inject(FollowingStore);
    TestBed.tick();
    const mugs = { id: 's1', name: 'Mugs', mall: false };
    http.expectOne('/api/v1/followed-shops').flush([mugs]);
    await vi.waitFor(() => expect(following.follows('s1')).toBe(true));

    const saving = following.toggle({ id: 's2', name: 'Cups', mall: true });
    expect(following.shops()?.map((shop) => shop.id)).toEqual(['s2', 's1']);
    http.expectOne('/api/v1/auth/csrf').flush({});
    http
      .expectOne({ method: 'PUT', url: '/api/v1/followed-shops/s2' })
      .flush({ type: 'x/following-full' }, { status: 409, statusText: 'Conflict' });
    await saving;
    expect(following.shops()).toEqual([mugs]);
    expect(following.error()).toContain('200');
  });
});
