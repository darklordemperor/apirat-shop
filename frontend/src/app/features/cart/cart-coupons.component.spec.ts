import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CheckoutPreview, Coupon, UsableCoupon } from '../../core/api/api.models';
import { CartCouponsComponent } from './cart-coupons.component';
import { pretendDialogs, quote } from './cart-samples';

const offer = (code: string, change: Partial<Coupon> = {}): UsableCoupon => ({
  discount: 10,
  coupon: {
    id: code,
    code,
    issuer: 'PLATFORM',
    scope: 'ALL',
    type: 'PRODUCT',
    discountKind: 'FIXED',
    discountValue: 10,
    minSpend: 0,
    maxDiscount: null,
    minTier: null,
    startsAt: null,
    expiresAt: '2027-02-01T00:00:00Z',
    perCustomerLimit: null,
    ...change,
  },
});

describe('CartCouponsComponent', () => {
  let fixture: ComponentFixture<CartCouponsComponent>;
  let http: HttpTestingController;
  const request = {
    variantIds: ['v1'],
    couponCodes: [],
    usePoints: false,
    carriers: {},
    apart: [],
  };

  const all = (selector: string): HTMLElement[] => [
    ...fixture.nativeElement.querySelectorAll(selector),
  ];
  const text = (selector: string): string =>
    all(selector)
      .map((element) => element.textContent!.replace(/\s+/g, ' ').trim())
      .join(' | ');
  const settle = async (): Promise<void> => {
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    pretendDialogs();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CartCouponsComponent);
    fixture.componentRef.setInput('request', request);
    fixture.componentRef.setInput('quote', quote());
    fixture.componentRef.setInput('loading', false);
    fixture.componentRef.setInput('error', undefined);
    fixture.componentRef.setInput('codes', []);
    fixture.detectChanges();
  });

  async function open(offers: UsableCoupon[], quota: object | null): Promise<void> {
    all('[data-testid=open-coupons]')[0].click();
    await settle();
    expect(fixture.nativeElement.querySelector('dialog').open).toBe(true);
    const asked = http.expectOne('/api/v1/coupons/quota');
    if (quota) {
      asked.flush(quota);
    } else {
      asked.flush(null, { status: 204, statusText: 'No Content' });
    }
    http.expectOne('/api/v1/auth/csrf').flush({});
    const usable = http.expectOne('/api/v1/checkout/coupons');
    expect(usable.request.body).toEqual(request);
    usable.flush(offers);
    await settle();
  }

  it('offers only what the customer can use, and replaces what does not go with it', async () => {
    const shipping = offer('FREESHIP', { type: 'SHIPPING' });
    await open([offer('SAVE10'), offer('SAVE5'), shipping], {
      tier: 'GOLD',
      monthlyQuota: 8,
      used: 3,
      periodEnd: '2027-02-01T00:00:00Z',
    });
    expect(text('[data-testid=member-quota]')).toContain('สมาชิก Gold · ใช้คูปองสมาชิกแล้ว 3 / 8');
    expect(all('[data-testid=coupon-offer]')).toHaveLength(3);

    const component = fixture.componentInstance;
    component.pick(offer('SAVE10').coupon);
    component.pick(shipping.coupon);
    expect(component.codes()).toEqual(['FREESHIP', 'SAVE10']);
    const applied = ['FREESHIP', 'SAVE10'].map((code) => ({
      code,
      issuer: 'PLATFORM',
      type: code === 'SAVE10' ? 'PRODUCT' : 'SHIPPING',
      discount: 10,
      replacement: false,
    }));
    const answered = quote({ appliedCoupons: applied, productDiscount: 10, shippingDiscount: 10 });
    fixture.componentRef.setInput('quote', answered);
    // Another choice of coupons does not load the list again
    fixture.componentRef.setInput('request', { ...request, couponCodes: ['FREESHIP', 'SAVE10'] });
    await settle();
    http.verify();
    expect(text('[data-testid=open-coupons]')).toContain('FREESHIP, SAVE10 −฿20.00');
    expect(text('[data-testid=coupon-offer]')).toContain('SAVE5');
    expect(all('[data-testid=coupon-offer]')).toHaveLength(1);

    component.pick(offer('SAVE5').coupon);
    expect(component.codes()).toEqual(['SAVE5', 'FREESHIP']);
    component.pick(offer('OWN', { issuer: 'SHOP' }).coupon);
    expect(component.codes()).toEqual(['OWN', 'SAVE5']);

    component.open.set(false);
    await settle();
    expect(fixture.nativeElement.querySelector('dialog').open).toBe(false);
    expect(text('dialog')).toBe('');
  });

  it('explains why a typed code does not apply', async () => {
    await open([], null);
    expect(text('[data-testid=member-quota]')).toContain('สมัครสมาชิก');
    expect(text('dialog')).toContain('ยังไม่มีคูปองที่ใช้ได้กับสินค้าที่เลือก');

    const input: HTMLInputElement = fixture.nativeElement.querySelector('dialog input');
    input.value = ' shop10 ';
    input.form!.dispatchEvent(new Event('submit', { cancelable: true }));
    expect(fixture.componentInstance.codes()).toEqual(['SHOP10']);
    fixture.componentRef.setInput(
      'quote',
      quote({
        appliedCoupons: [
          { code: 'BEST15', issuer: 'PLATFORM', type: 'PRODUCT', discount: 15, replacement: true },
        ],
        removedCoupons: [{ code: 'SHOP10', reason: 'OTHER_SHOP' }],
      }) as CheckoutPreview,
    );
    fixture.detectChanges();
    expect(text('[data-testid=applied-coupon]')).toContain('BEST15');
    expect(text('[data-testid=removed-coupon]')).toContain('ร้านที่ออกคูปองเพียงร้านเดียว');

    all('[data-testid=removed-coupon] button')[0].click();
    expect(fixture.componentInstance.codes()).toEqual([]);
  });

  it('lets the customer go on when there is no price', async () => {
    const retried = vi.fn();
    fixture.componentInstance.retried.subscribe(retried);
    fixture.componentRef.setInput('codes', ['BROKEN']);
    fixture.componentRef.setInput('error', new Error('down'));
    await open([], null);
    const press = (label: string): void =>
      all('dialog [role=alert] button')
        .find((button) => button.textContent!.includes(label))!
        .click();
    press('ลองใหม่');
    expect(retried).toHaveBeenCalled();
    press('ไม่ใช้คูปอง');
    expect(fixture.componentInstance.codes()).toEqual([]);
  });
});
