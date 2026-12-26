import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { Coupon } from '../../core/api/api.models';
import { AuthStore } from '../../core/auth/auth.store';
import { MyCouponsPageComponent } from './my-coupons.page';

const COUPON: Coupon = {
  id: 'c1',
  code: 'SAVE',
  issuer: 'PLATFORM',
  scope: 'ALL',
  type: 'PRODUCT',
  discountKind: 'FIXED',
  discountValue: 20,
  minSpend: 0,
  maxDiscount: null,
  minTier: null,
  startsAt: null,
  perCustomerLimit: null,
  expiresAt: '2027-01-01T00:00:00Z',
};

describe('MyCouponsPageComponent', () => {
  let fixture: ComponentFixture<MyCouponsPageComponent>;
  let http: HttpTestingController;
  const loginWithKeycloak = vi.fn();
  let signedIn: boolean;

  function open(customer: boolean): void {
    signedIn = customer;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: AuthStore,
          useValue: {
            initialized: () => true,
            isCustomer: () => signedIn,
            isAuthenticated: () => signedIn,
            loginWithKeycloak,
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MyCouponsPageComponent);
    fixture.detectChanges();
  }

  const mine = (): HTMLElement =>
    fixture.nativeElement.querySelector('[data-testid=my-coupons]') as HTMLElement;
  const offers = (): HTMLElement =>
    fixture.nativeElement.querySelector('[data-testid=coupon-offers]') as HTMLElement;

  it('collects an offer at once and takes it back when that fails', async () => {
    open(true);
    http
      .expectOne('/api/v1/coupons/collected')
      .flush([{ coupon: { ...COUPON, id: 'c2', code: 'GONE' }, rejection: 'USED_UP' }]);
    http.expectOne('/api/v1/coupons/offers').flush([COUPON]);
    await fixture.whenStable();
    expect(mine().textContent).toContain('GONE');
    expect(mine().textContent).toContain('คูปองถูกใช้ครบจำนวนแล้ว');
    expect(mine().querySelector('a')).toBeNull();

    offers().querySelector('button')!.click();
    fixture.detectChanges();
    expect(mine().textContent).toContain('SAVE');
    expect(offers().querySelector('button')).toBeNull();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/coupons/c1/collected');
    expect(request.request.method).toBe('PUT');
    request.flush({ type: '/problems/coupons-full' }, { status: 409, statusText: 'Conflict' });
    await vi.waitFor(() => expect(offers().querySelector('[role=alert]')).not.toBeNull());
    expect(offers().textContent).toContain('เก็บคูปองครบจำนวนแล้ว');
    expect(mine().textContent).not.toContain('SAVE');

    mine().querySelector('button')!.click();
    fixture.detectChanges();
    http.expectOne('/api/v1/auth/csrf').flush({});
    expect(http.expectOne('/api/v1/coupons/c2/collected').request.method).toBe('DELETE');
    expect(mine().textContent).toContain('ยังไม่มีคูปองที่เก็บไว้');
  });

  it('asks who is not signed in to do so', async () => {
    open(false);
    http.expectOne('/api/v1/coupons/offers').flush([COUPON]);
    await fixture.whenStable();
    offers().querySelector('button')!.click();
    expect(loginWithKeycloak).toHaveBeenCalledOnce();
    http.expectNone('/api/v1/coupons/c1/collected');
  });
});
