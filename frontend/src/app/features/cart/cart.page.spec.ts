import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { answerPreview, CART, pretendDialogs, quote } from './cart-samples';
import { CartPageComponent } from './cart.page';

describe('CartPageComponent', () => {
  let fixture: ComponentFixture<CartPageComponent>;
  let http: HttpTestingController;

  const text = (selector: string): string =>
    fixture.nativeElement.querySelector(selector)?.textContent.replace(/\s+/g, ' ').trim() ?? '';
  const box = (selector: string): HTMLInputElement => fixture.nativeElement.querySelector(selector);

  async function show(cart: object = CART, params: Record<string, string> = {}): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { queryParamMap: convertToParamMap(params) } },
        },
      ],
    });
    pretendDialogs();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CartPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/cart').flush(cart);
    http.expectOne('/api/v1/cart/saved').flush({ shops: [] });
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
  }

  it('is only for choosing, and shows what the goods cost without the delivery', async () => {
    await show();
    expect(await answerPreview(fixture, http, quote())).toEqual({
      variantIds: ['v1'],
      couponCodes: [],
      usePoints: false,
      carriers: {},
      apart: [],
    });
    expect(text('[data-testid=mall-badge]')).toBe('Mall');
    expect(text('app-regular-price')).toBe('ราคาปกติ ฿125.00');
    expect(text('[data-testid=cart-total]')).toBe('฿100.00');
    expect(text('[data-testid=open-coupons]')).toContain('เลือกหรือใส่รหัส');
    expect(fixture.nativeElement.querySelector('app-cart-address, app-cart-shipping')).toBeNull();
    // Nobody asks for coupons before the sheet is open
    http.verify();

    fixture.componentInstance.couponCodes.set(['SAVE15']);
    fixture.detectChanges();
    const applied = [
      { code: 'SAVE15', issuer: 'PLATFORM', type: 'PRODUCT', discount: 15, replacement: false },
    ];
    await answerPreview(fixture, http, quote({ productDiscount: 15, appliedCoupons: applied }));
    expect(text('[data-testid=cart-total]')).toBe('฿85.00');
    expect(text('[data-testid=open-coupons]')).toContain('SAVE15 −฿15.00');
  });

  it('selects the goods of a shop together', async () => {
    const [shop] = CART.shops;
    const [shirt] = shop.items;
    const items = [
      shirt,
      { ...shirt, variantId: 'v2' },
      { ...shirt, variantId: 'v3', available: 0 },
    ];
    const closed = { ...shop, shopId: 's2', opensOn: '2027-02-01' };
    await show({ shops: [{ ...shop, items }, closed] }, { only: 'v1' });
    const page = fixture.componentInstance;
    expect([...page.selected()]).toEqual(['v1']);
    expect(box('[data-testid=select-shop]').indeterminate).toBe(true);
    const shops = fixture.nativeElement.querySelectorAll('[data-testid=select-shop]');
    expect(shops[1].disabled).toBe(true);

    box('[data-testid=select-shop]').click();
    fixture.detectChanges();
    expect([...page.selected()]).toEqual(['v1', 'v2']);
    expect(box('[data-testid=select-shop]').checked).toBe(true);

    box('[data-testid=select-shop]').click();
    fixture.detectChanges();
    expect(page.selected().size).toBe(0);
    expect(box('[data-testid=open-coupons]').disabled).toBe(true);
    expect(box('[data-testid=cart-bar] app-shop-button button').disabled).toBe(true);
  });

  it('goes on to confirm the order, and keeps the choice for the way back', async () => {
    await show(CART, { coupons: 'SAVE15' });
    expect(await answerPreview(fixture, http, quote())).toMatchObject({ couponCodes: ['SAVE15'] });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    box('[data-testid=cart-bar] app-shop-button button').click();
    await fixture.whenStable();
    expect(navigate.mock.calls).toEqual([
      [['/cart'], { queryParams: { only: 'v1', coupons: 'SAVE15' }, replaceUrl: true }],
      [['/checkout'], { queryParams: { items: 'v1', coupons: 'SAVE15' } }],
    ]);
  });

  it('keeps an item for later, and brings it back', async () => {
    await show();
    await answerPreview(fixture, http, quote());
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
});
