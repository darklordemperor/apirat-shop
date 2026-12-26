import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { AuthStore } from './auth/auth.store';
import { WishlistStore } from './wishlist.store';

describe('WishlistStore', () => {
  let http: HttpTestingController;
  let auth: AuthStore;
  let wishlist: WishlistStore;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthStore);
    wishlist = TestBed.inject(WishlistStore);
  });

  it('takes a heart back when it could not be saved', async () => {
    auth.setSessionForTest({
      authenticated: true,
      user: { id: 'u1', username: 'c', displayName: 'C', email: 'c@x', roles: ['CUSTOMER'] },
    });
    TestBed.tick();
    http.expectOne('/api/v1/wishlist/product-ids').flush(['p1']);
    await vi.waitFor(() => expect(wishlist.has('p1')).toBe(true));

    const saving = wishlist.toggle('p2');
    expect(wishlist.has('p2')).toBe(true);
    http.expectOne('/api/v1/auth/csrf').flush({});
    http
      .expectOne({ method: 'PUT', url: '/api/v1/wishlist/p2' })
      .flush({ type: 'x/wishlist-full' }, { status: 409, statusText: 'Conflict' });
    await saving;
    expect([wishlist.has('p1'), wishlist.has('p2')]).toEqual([true, false]);
    expect(wishlist.error()).toContain('เต็ม');
  });

  it('asks visitors to sign in, once it is known that nobody is', async () => {
    const login = vi.spyOn(auth, 'loginWithKeycloak').mockImplementation(() => undefined);
    const pressed = wishlist.toggle('p1');
    expect(login).not.toHaveBeenCalled();
    http.expectOne('/api/v1/auth/session').flush({ authenticated: false, user: null });
    await pressed;
    expect(login).toHaveBeenCalled();
    expect(wishlist.has('p1')).toBe(false);
    http.expectNone('/api/v1/wishlist/product-ids');
  });
});
