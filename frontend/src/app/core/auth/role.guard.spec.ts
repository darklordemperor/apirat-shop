import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  provideRouter,
  RouterStateSnapshot,
  UrlTree,
} from '@angular/router';
import { AuthStore } from './auth.store';
import { requireRole, requireShop } from './role.guard';

describe('requireRole guard', () => {
  const route = {} as ActivatedRouteSnapshot;
  const state = { url: '/seller' } as RouterStateSnapshot;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
  });

  it('redirects CUSTOMER away from SELLER route', async () => {
    const authStore = TestBed.inject(AuthStore);
    authStore.setSessionForTest({
      authenticated: true,
      user: {
        id: 'sub-1',
        username: 'customer1',
        email: 'customer1@apirat.local',
        displayName: 'Somchai Buyer',
        roles: ['CUSTOMER'],
      },
    });

    const result = await TestBed.runInInjectionContext(() => requireRole('SELLER')(route, state));
    expect(result instanceof UrlTree).toBe(true);
    expect((result as UrlTree).toString()).toContain('/unauthorized?required=SELLER');
  });

  it('allows SELLER into SELLER route', async () => {
    const authStore = TestBed.inject(AuthStore);
    authStore.setSessionForTest({
      authenticated: true,
      user: {
        id: 'sub-2',
        username: 'seller1',
        email: 'seller1@apirat.local',
        displayName: 'Nicha Merchant',
        roles: ['CUSTOMER', 'SELLER'],
      },
    });

    const result = await TestBed.runInInjectionContext(() => requireRole('SELLER')(route, state));
    expect(result).toBe(true);
  });

  it('allows ADMIN into ADMIN route', async () => {
    const authStore = TestBed.inject(AuthStore);
    authStore.setSessionForTest({
      authenticated: true,
      user: {
        id: 'sub-3',
        username: 'admin1',
        email: 'admin1@apirat.local',
        displayName: 'Apirat Admin',
        roles: ['CUSTOMER', 'ADMIN'],
      },
    });

    const result = await TestBed.runInInjectionContext(() => requireRole('ADMIN')(route, state));
    expect(result).toBe(true);
  });

  it('lets staff into the part of the shop they may work in', async () => {
    TestBed.inject(AuthStore).setSessionForTest(
      {
        authenticated: true,
        user: { id: 's', username: 's', email: null, displayName: 'S', roles: ['CUSTOMER'] },
      },
      { id: 'm', shopName: 'Mugs', ownerName: 'N', permissions: ['CHAT'], accepted: true },
    );
    const enter = (needed?: 'ANY' | 'CHAT' | 'ORDERS') =>
      TestBed.runInInjectionContext(() => requireShop(needed)(route, state));
    expect(await enter('ANY')).toBe(true);
    expect(await enter('CHAT')).toBe(true);
    for (const forbidden of [await enter('ORDERS'), await enter()]) {
      expect((forbidden as UrlTree).toString()).toContain('required=SHOP_PERMISSION');
    }
  });
});
