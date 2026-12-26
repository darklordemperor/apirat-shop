import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { SavedAddress } from '../../core/api/api.models';
import { answerPreview, CART, pretendDialogs, quote } from './cart-samples';
import { ConfirmOrderPageComponent } from './confirm-order.page';

describe('ConfirmOrderPageComponent', () => {
  let fixture: ComponentFixture<ConfirmOrderPageComponent>;
  let http: HttpTestingController;

  const text = (selector: string): string =>
    fixture.nativeElement.querySelector(selector)?.textContent.replace(/\s+/g, ' ').trim() ?? '';

  async function show(items: string, balance: number): Promise<void> {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: { queryParamMap: convertToParamMap({ items, coupons: 'SHOP10' }) },
          },
        },
      ],
    });
    pretendDialogs();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ConfirmOrderPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/cart').flush(CART);
    http.expectOne('/api/v1/users/me/addresses').flush([]);
    http.expectOne('/api/v1/wallet').flush({ balance });
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
  }

  beforeEach(async () => {
    await show('v1,gone', 130);
    expect(await answerPreview(fixture, http, quote())).toEqual({
      variantIds: ['v1'],
      couponCodes: ['SHOP10'],
      usePoints: false,
      carriers: {},
      apart: [],
    });
  });

  it('orders with the coupons and the total of the preview, and pays as chosen', async () => {
    const page = fixture.componentInstance;
    expect(text('[data-testid=confirm-item]')).toContain('฿100.00 × 1');
    expect(text('[role=alert]')).toContain('ซื้อไม่ได้แล้ว');
    expect(text('[data-testid=cart-total]')).toBe('฿140.00');
    expect(text('[data-testid=cart-shipping]')).toContain('ซื้อเพิ่มอีก ฿50.00 ส่งฟรี');
    expect(text('[data-testid=cart-shipping]')).toContain('ไปรษณีย์ไทย · ฿40.00');
    expect(text('[data-testid=pay-option-wallet]')).toContain('ขาดอีก ฿10.00');

    const discounted = quote({
      productDiscount: 15,
      grandTotal: 125,
      appliedCoupons: [
        { code: 'BEST15', issuer: 'PLATFORM', type: 'PRODUCT', discount: 15, replacement: true },
      ],
      removedCoupons: [{ code: 'SHOP10', reason: 'OTHER_SHOP' }],
    });
    page.address.setValue({
      recipientName: 'A',
      phone: '0812345678',
      address: 'B',
      postalCode: '50200',
    });
    fixture.detectChanges();
    expect(await answerPreview(fixture, http, discounted)).toMatchObject({ postalCode: '50200' });
    expect(text('[data-testid=cart-total]')).toBe('฿125.00');

    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const gift: HTMLElement = fixture.nativeElement.querySelector('app-cart-gift');
    gift.querySelector('input')!.click();
    fixture.detectChanges();
    const wish = gift.querySelector('textarea')!;
    wish.value = 'Happy birthday';
    wish.dispatchEvent(new Event('input'));
    const placing = page.placeOrder();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const placed = http.expectOne('/api/v1/checkout');
    expect(placed.request.body).toMatchObject({
      gift: { message: 'Happy birthday', hidePrices: true },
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
    // The coupon made it cheap enough for the wallet
    expect(navigate).toHaveBeenCalledWith(['/checkout', 'c1'], {
      state: { payWith: 'WALLET' },
      replaceUrl: true,
    });
  });

  it('lets the customer choose how to pay', async () => {
    const page = fixture.componentInstance['payment']();
    const options: HTMLInputElement[] = [
      ...fixture.nativeElement.querySelectorAll('app-payment-options input'),
    ];
    expect(options.map((option) => option.disabled)).toEqual([true, false, false, false]);
    expect(page.choice()).toBe('SUCCESS');
    options[3].click();
    expect(page.choice()).toBeUndefined();
    // Too expensive for the wallet again
    page.wanted.set('WALLET');
    expect(page.choice()).toBe('SUCCESS');
  });

  it('orders in cash without paying, but not a present', async () => {
    const page = fixture.componentInstance;
    const cash: HTMLInputElement = fixture.nativeElement.querySelector(
      '[data-testid=pay-option-cash] input',
    );
    cash.click();
    page.gift.set({ message: '', hidePrices: true });
    fixture.detectChanges();
    expect(cash.disabled).toBe(true);
    expect(text('[data-testid=pay-option-cash]')).toContain('ของขวัญ');
    expect(page['payment']().choice()).toBe('SUCCESS');
    page.gift.set(null);
    page.address.setValue({
      recipientName: 'A',
      phone: '0812345678',
      address: 'B',
      postalCode: '10110',
    });
    page.saveAddress.set(false);
    fixture.detectChanges();
    await answerPreview(fixture, http, quote());
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const placing = page.placeOrder();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const placed = http.expectOne('/api/v1/checkout');
    expect(placed.request.body).toMatchObject({ cashOnDelivery: true, gift: null });
    placed.flush({ id: 'c1' });
    await placing;
    expect(navigate).toHaveBeenCalledWith(['/checkout', 'c1'], {
      state: { payWith: undefined },
      replaceUrl: true,
    });
  });

  it('sends the customer back when there is nothing to order', async () => {
    await show('gone', 0);
    expect(text('.panel')).toContain('ไม่มีสินค้าที่เลือกไว้');
    http.verify();
  });

  it('shows the new price when it changed in the meantime', async () => {
    const page = fixture.componentInstance;
    await page.placeOrder();
    expect(page.error()).toContain('ที่อยู่จัดส่ง');

    page.address.setValue({
      recipientName: 'A',
      phone: '0812345678',
      address: 'B',
      postalCode: '10110',
    });
    fixture.detectChanges();
    await answerPreview(fixture, http, quote());
    const placing = page.placeOrder();
    http.expectOne('/api/v1/auth/csrf').flush({});
    http
      .expectOne('/api/v1/checkout')
      .flush({ type: 'https://x/price-changed' }, { status: 409, statusText: 'Conflict' });
    await placing;
    fixture.detectChanges();
    expect(page.error()).not.toBe('');
    http.expectOne('/api/v1/cart');
  });

  it('shows what promotions take off, and what is missing for another one', async () => {
    fixture.componentInstance.couponCodes.set(['any']);
    fixture.detectChanges();
    await answerPreview(
      fixture,
      http,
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
    const asked = await answerPreview(fixture, http, quote({ shippingTotal: 60, grandTotal: 160 }));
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
    await answerPreview(fixture, http, withParcels(false, 40));
    expect(text('[data-testid=ships-on]')).toContain('พร้อมกัน');
    expect(text('[data-testid=send-apart]')).toContain('฿80.00');

    fixture.nativeElement.querySelector('[data-testid=send-apart] input').click();
    fixture.detectChanges();
    expect(await answerPreview(fixture, http, withParcels(true, 80))).toMatchObject({
      apart: ['s1'],
    });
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
    await answerPreview(fixture, http, withParcels(true, 80));
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const placing = page.placeOrder();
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
    await answerPreview(fixture, http, quote());
    expect(fixture.nativeElement.querySelector('app-address-fields')).toBeNull();

    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    for (const [choice, name] of [
      [undefined, 'home'],
      ['work', 'work'],
    ] as const) {
      page.chosenAddressId.set(choice);
      const placing = page.placeOrder();
      http.expectOne('/api/v1/auth/csrf').flush({});
      const placed = http.expectOne('/api/v1/checkout');
      expect(placed.request.body).toMatchObject({ recipientName: name, address: name });
      placed.flush({ id: 'c1' });
      await placing;
    }

    page.chosenAddressId.set('');
    fixture.detectChanges();
    await answerPreview(fixture, http, quote());
    expect(fixture.nativeElement.querySelector('app-address-fields')).not.toBeNull();
  });

  it('uses points only when the customer wants to', async () => {
    const points = { balance: 1200, usable: 50, earned: 1 };
    fixture.componentInstance.couponCodes.set(['X']);
    fixture.detectChanges();
    expect(await answerPreview(fixture, http, quote({ points }))).toMatchObject({
      usePoints: false,
    });
    expect(text('[data-testid=cart-points]')).toContain('มี 1,200 แต้ม');
    fixture.nativeElement.querySelector('[data-testid=cart-points] input').click();
    fixture.detectChanges();
    const cheaper = quote({ points, pointsDiscount: 50, grandTotal: 90 });
    expect(await answerPreview(fixture, http, cheaper)).toMatchObject({ usePoints: true });
    expect(text('[data-testid=cart-total]')).toBe('฿90.00');
  });

  it('does not let the customer order while the discount is unknown', async () => {
    const page = fixture.componentInstance;
    page.couponCodes.set(['BROKEN']);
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
    await answerPreview(fixture, http, quote());
    expect(page.awaitingQuote()).toBe(false);
    expect(text('[data-testid=cart-total]')).toBe('฿140.00');
  });
});
