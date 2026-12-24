import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { SavedAddress } from '../../core/api/api.models';
import { CartPageComponent } from './cart.page';

describe('CartPageComponent coupons', () => {
  let fixture: ComponentFixture<CartPageComponent>;
  let http: HttpTestingController;

  const text = (selector: string): string =>
    fixture.nativeElement.querySelector(selector)?.textContent.replace(/\s+/g, ' ').trim() ?? '';

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CartPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/cart').flush({
      shops: [
        {
          shopId: 's1',
          shopName: 'Shop',
          mall: true,
          freeShippingFrom: 150,
          opensOn: null,
          items: [
            {
              variantId: 'v1',
              productSlug: 'shirt',
              productName: 'Shirt',
              optionLabel: '',
              unitPrice: 100,
              regularPrice: 125,
              quantity: 1,
              lineTotal: 100,
              sellable: true,
              available: 5,
              imageUrl: null,
            },
          ],
        },
      ],
    });
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    http.expectOne('/api/v1/cart/saved').flush({ shops: [] });
    http.expectOne((request) => request.url === '/api/v1/coupons').flush([]);
    http.expectOne('/api/v1/coupons/quota').flush({
      tier: 'GOLD',
      monthlyQuota: 8,
      used: 3,
      periodEnd: '2027-02-01T00:00:00Z',
    });
    http.expectOne('/api/v1/users/me/addresses').flush([]);
    expect(await answerPreview(quote())).toEqual({
      variantIds: ['v1'],
      couponCodes: [],
      usePoints: false,
      carriers: {},
      apart: [],
    });
  });

  it('orders with the coupons and the total of the preview, and says why one was removed', async () => {
    const page = fixture.componentInstance;
    expect(text('[data-testid=cart-total]')).toBe('฿140.00');
    expect(text('[data-testid=mall-badge]')).toBe('Mall');
    expect(text('[data-testid=cart-shipping]')).toContain('ซื้อเพิ่มอีก ฿50.00 ส่งฟรี');
    expect(text('[data-testid=cart-shipping]')).toContain('ไปรษณีย์ไทย · ฿40.00');
    expect(text('app-regular-price')).toBe('ราคาปกติ ฿125.00');
    expect(text('[data-testid=member-quota]')).toContain('สมาชิก Gold · ใช้คูปองสมาชิกแล้ว 3 / 8');

    page.applyCoupon(' shop10 ');
    fixture.detectChanges();
    const discounted = quote({
      productDiscount: 15,
      grandTotal: 125,
      appliedCoupons: [
        { code: 'BEST15', issuer: 'PLATFORM', type: 'PRODUCT', discount: 15, replacement: true },
      ],
      removedCoupons: [{ code: 'SHOP10', reason: 'OTHER_SHOP' }],
    });
    expect(await answerPreview(discounted)).toMatchObject({ couponCodes: ['SHOP10'] });
    expect(text('[data-testid=applied-coupon]')).toContain('BEST15');
    expect(text('[data-testid=removed-coupon]')).toContain('ร้านที่ออกคูปองเพียงร้านเดียว');
    expect(text('[data-testid=cart-total]')).toBe('฿125.00');

    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    page.address.setValue({
      recipientName: 'A',
      phone: '0812345678',
      address: 'B',
      postalCode: '50200',
    });
    fixture.detectChanges();
    expect(await answerPreview(discounted)).toMatchObject({ postalCode: '50200' });
    const placing = page.checkout();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const placed = http.expectOne('/api/v1/checkout');
    expect(placed.request.body).toMatchObject({
      couponCodes: ['BEST15'],
      expectedTotal: 125,
      postalCode: '50200',
      carriers: { s1: 'THAILAND_POST' },
    });
    placed.flush({ id: 'c1' });
    await new Promise((resolve) => setTimeout(resolve));
    // A new address is saved, but that may fail without a word: the order is placed
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne('/api/v1/users/me/addresses').flush({}, { status: 503, statusText: 'Down' });
    await placing;
    expect(page.error()).toBe('');
  });

  it('shows what promotions take off, and what is missing for another one', async () => {
    fixture.componentInstance.toggle('v1');
    fixture.componentInstance.toggle('v1');
    fixture.componentInstance.applyCoupon('any');
    fixture.detectChanges();
    await answerPreview(
      quote({
        merchandiseTotal: 90,
        grandTotal: 130,
        bundles: [{ bundleId: 'b1', name: 'Pair', discount: 10 }],
        bundleHints: [{ shopId: 's1', name: 'Three', kind: 'QUANTITY', percent: 15, missing: 2 }],
      }),
    );
    const summary = fixture.nativeElement.querySelector('dl').textContent;
    expect(summary).toContain('฿100.00');
    expect(summary).toContain('โปรโมชัน: Pair');
    expect(summary).toContain('−฿10.00');
    expect(text('[data-testid=bundle-hints]')).toBe('Three — เพิ่มอีก 2 ชิ้น ลด 15%');
    expect(text('[data-testid=cart-total]')).toBe('฿130.00');
  });

  it('asks for the price with another carrier, and keeps the old one until then', async () => {
    const select = fixture.nativeElement.querySelector('app-cart-shipping select');
    select.value = 'FLASH_EXPRESS';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(fixture.componentInstance.awaitingQuote()).toBe(true);
    expect(text('[data-testid=cart-total]')).toBe('฿140.00');
    const asked = await answerPreview(quote({ shippingTotal: 60, grandTotal: 160 }));
    expect(asked).toMatchObject({ carriers: { s1: 'FLASH_EXPRESS' } });
    expect(text('[data-testid=cart-total]')).toBe('฿160.00');
  });

  it('sends pre-orders apart when the customer wants it', async () => {
    const withParcels = (apart: boolean, fee: number): object => {
      const base = quote({ shippingTotal: fee, grandTotal: 100 + fee }) as { shops: object[] };
      const parcels = { apart, feeTogether: 40, feeApart: 80 };
      return {
        ...base,
        shops: [{ ...base.shops[0], shippingFee: fee, shipsOn: '2027-02-01', parcels }],
      };
    };
    const page = fixture.componentInstance;
    page.preview.reload();
    fixture.detectChanges();
    await answerPreview(withParcels(false, 40));
    expect(text('[data-testid=ships-on]')).toContain('พร้อมกัน');
    expect(text('[data-testid=send-apart]')).toContain('฿80.00');

    fixture.nativeElement.querySelector('[data-testid=send-apart] input').click();
    fixture.detectChanges();
    expect(await answerPreview(withParcels(true, 80))).toMatchObject({ apart: ['s1'] });
    expect(text('[data-testid=ships-on]')).toContain('ส่งก่อน');
    expect(text('[data-testid=cart-shipping]')).not.toContain('ซื้อเพิ่มอีก');
    expect(text('[data-testid=cart-total]')).toBe('฿180.00');

    page['addressBook'].set([
      {
        id: 'home',
        isDefault: true,
        recipientName: 'A',
        phone: '0812345678',
        address: 'A',
        postalCode: '10110',
      },
    ]);
    fixture.detectChanges();
    await answerPreview(withParcels(true, 80));
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const placing = page.checkout();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const placed = http.expectOne('/api/v1/checkout');
    expect(placed.request.body).toMatchObject({ apart: ['s1'], expectedTotal: 180 });
    placed.flush({ id: 'c1' });
    await placing;
  });

  it('delivers to the default address unless another one is chosen', async () => {
    const page = fixture.componentInstance;
    const saved = (id: string, isDefault: boolean): SavedAddress => ({
      id,
      isDefault,
      recipientName: id,
      phone: '0812345678',
      address: id,
      postalCode: '10110',
    });
    page['addressBook'].set([saved('home', true), saved('work', false)]);
    fixture.detectChanges();
    await answerPreview(quote());
    expect(fixture.nativeElement.querySelector('app-address-fields')).toBeNull();

    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    for (const [choice, name] of [
      [undefined, 'home'],
      ['work', 'work'],
    ] as const) {
      page.chosenAddressId.set(choice);
      const placing = page.checkout();
      http.expectOne('/api/v1/auth/csrf').flush({});
      const placed = http.expectOne('/api/v1/checkout');
      expect(placed.request.body).toMatchObject({ recipientName: name, address: name });
      placed.flush({ id: 'c1' });
      await placing;
    }

    page.chosenAddressId.set('');
    fixture.detectChanges();
    await answerPreview(quote());
    expect(fixture.nativeElement.querySelector('app-address-fields')).not.toBeNull();
  });

  it('uses points only when the customer wants to', async () => {
    const points = { balance: 1200, usable: 50, earned: 1 };
    fixture.componentInstance.applyCoupon('X');
    fixture.detectChanges();
    expect(await answerPreview(quote({ points }))).toMatchObject({ usePoints: false });
    expect(text('[data-testid=cart-points]')).toContain('มี 1,200 แต้ม');
    fixture.nativeElement.querySelector('[data-testid=cart-points] input').click();
    fixture.detectChanges();
    const cheaper = quote({ points, pointsDiscount: 50, grandTotal: 90 });
    expect(await answerPreview(cheaper)).toMatchObject({ usePoints: true });
    expect(text('[data-testid=cart-total]')).toBe('฿90.00');
  });

  it('does not let the customer order while the discount is unknown', async () => {
    const page = fixture.componentInstance;
    page.applyCoupon('BROKEN');
    fixture.detectChanges();
    await new Promise((resolve) => setTimeout(resolve));
    expect(page.awaitingQuote()).toBe(true);
    http.expectOne('/api/v1/auth/csrf').flush({});
    http
      .expectOne('/api/v1/checkout/preview')
      .flush({ detail: 'down' }, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    expect(page.awaitingQuote()).toBe(true);

    page.couponCodes.set([]);
    fixture.detectChanges();
    await answerPreview(quote());
    expect(page.awaitingQuote()).toBe(false);
    expect(text('[data-testid=cart-total]')).toBe('฿140.00');
  });

  it('keeps an item for later, and brings it back', async () => {
    const press = (selector: string, label: string): void =>
      [...fixture.nativeElement.querySelectorAll(`${selector} button`)]
        .find((button: HTMLElement) => button.textContent?.includes(label))
        .click();
    const settle = async (): Promise<void> => {
      await new Promise((resolve) => setTimeout(resolve));
      fixture.detectChanges();
    };
    const cart = fixture.componentInstance.cart.value() ?? null;
    expect(text('app-saved-items')).toBe('');

    press('[data-testid=cart-item]', 'เก็บไว้ซื้อทีหลัง');
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne('/api/v1/cart/items/v1/save').flush(null);
    await settle();
    http.expectOne('/api/v1/cart').flush({ shops: [] });
    http.expectOne('/api/v1/cart/saved').flush(cart);
    await settle();
    expect(text('h1 + .panel')).toContain('ยังไม่มีสินค้าในตะกร้า');
    expect(text('app-saved-items h2')).toBe('เก็บไว้ซื้อทีหลัง (1)');
    expect(text('[data-testid=saved-item]')).toContain('จำนวน 1');

    press('[data-testid=saved-item]', 'ย้ายกลับไปตะกร้า');
    http.expectOne('/api/v1/auth/csrf').flush({});
    http
      .expectOne('/api/v1/cart/saved/v1/put-back')
      .flush({ type: 'https://x/cart-full' }, { status: 409, statusText: 'Conflict' });
    await settle();
    http.expectOne('/api/v1/cart').flush({ shops: [] });
    http.expectOne('/api/v1/cart/saved').flush(cart);
    await settle();
    expect(text('[role=alert]')).not.toBe('');

    press('[data-testid=saved-item]', 'ลบ');
    http.expectOne('/api/v1/auth/csrf').flush({});
    expect(http.expectOne('/api/v1/cart/saved/v1').request.method).toBe('DELETE');
  });

  function quote(change: object = {}): object {
    return {
      merchandiseTotal: 100,
      shippingTotal: 40,
      productDiscount: 0,
      shippingDiscount: 0,
      pointsDiscount: 0,
      points: { balance: 0, usable: 0, earned: 1 },
      grandTotal: 140,
      shops: [
        {
          shopId: 's1',
          subtotal: 100,
          shippingFee: 40,
          weightGrams: 500,
          carrier: 'THAILAND_POST',
          carriers: [
            { carrier: 'THAILAND_POST', fee: 40 },
            { carrier: 'FLASH_EXPRESS', fee: 60 },
          ],
        },
      ],
      appliedCoupons: [],
      removedCoupons: [],
      bundles: [],
      bundleHints: [],
      ...change,
    };
  }

  /** Every write asks for the CSRF token first. */
  async function answerPreview(body: object): Promise<unknown> {
    await new Promise((resolve) => setTimeout(resolve));
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/checkout/preview');
    request.flush(body);
    await fixture.whenStable();
    return request.request.body;
  }
});
