import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { ShopPageComponent } from './shop.page';

const SHOP = {
  id: 's1',
  name: 'Tech Hub',
  description: 'Gadgets',
  shippingOptions: [
    { carrier: 'OTHER', baseFee: 40, upcountryExtra: 0, remoteExtra: 0, extraKgFee: 0 },
  ],
  freeShippingFrom: 500,
  mall: true,
  followers: 5,
  holiday: null,
};
const CARD = {
  id: 'p1',
  slug: 'mouse',
  name: 'Mouse',
  imageUrl: null,
  shopId: 's1',
  shopName: 'Tech Hub',
  mall: true,
  followers: 5,
  holiday: null,
  minPrice: 100,
  maxPrice: 100,
  regularMinPrice: 100,
  onSale: false,
  variantCount: 1,
  ratingAverage: null,
  ratingCount: 0,
};

describe('ShopPageComponent', () => {
  let fixture: ComponentFixture<ShopPageComponent>;
  let http: HttpTestingController;

  beforeEach(() => {
    const paramMap = convertToParamMap({ id: 's1' });
    const queryParamMap = convertToParamMap({ sort: 'PRICE_ASC', page: '1' });
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: { paramMap, queryParamMap },
            paramMap: of(paramMap),
            queryParamMap: of(queryParamMap),
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ShopPageComponent);
    fixture.detectChanges();
  });

  const element = (): HTMLElement => fixture.nativeElement;

  it('shows the shop with only its own products', async () => {
    http.expectOne('/api/v1/shops/s1').flush(SHOP);
    const front = await vi.waitFor(() => http.expectOne('/api/v1/shops/s1/front'));
    http.expectNone((r) => r.url === '/api/v1/products');
    front.flush({
      coverUrl: '/cover',
      featured: [{ ...CARD, id: 'p9', name: 'Keyboard' }],
      groups: [{ id: 'g1', name: 'For work', products: 3 }],
    });
    const request = await vi.waitFor(() => http.expectOne((r) => r.url === '/api/v1/products'));
    expect(request.request.params.get('shopId')).toBe('s1');
    expect(request.request.params.get('sort')).toBe('PRICE_ASC');
    expect(request.request.params.get('page')).toBe('1');
    expect(request.request.params.has('group')).toBe(false);
    request.flush({ items: [CARD], page: 1, size: 20, totalItems: 21, totalPages: 2 });
    const stock = await vi.waitFor(() =>
      http.expectOne((r) => r.url === '/api/v1/inventory/in-stock'),
    );
    stock.flush(['p1']);
    http.expectOne('/api/v1/coupons/offers?shopId=s1').flush([]);
    http
      .expectOne('/api/v1/shops/s1/response-time')
      .flush({ responseTime: { answeredPercent: 95, typicalMinutes: 90 } });
    await fixture.whenStable();

    expect(element().querySelector('[data-testid=shop-cover]')!.getAttribute('src')).toBe('/cover');
    // Only on the first page
    expect(element().querySelector('[data-testid=featured]')).toBeNull();
    const groups = [...element().querySelectorAll('nav button[aria-pressed]')];
    expect(groups.map((button) => button.textContent.trim())).toEqual(['ทั้งหมด', 'For work (3)']);
    expect(groups.map((button) => button.getAttribute('aria-pressed'))).toEqual(['true', 'false']);
    expect(element().querySelector('h1')?.textContent).toContain('Tech Hub');
    expect(element().textContent).toContain('ตอบแชต 95%');
    expect(element().textContent).toContain('ภายใน 2 ชั่วโมง');
    expect(element().textContent).toContain('ค่าจัดส่ง ฿40.00 · ซื้อครบ ฿500.00 ส่งฟรี');
    expect(element().querySelectorAll('[data-testid="mall-badge"]')).toHaveLength(1);
    expect(element().querySelector('article a')?.getAttribute('href')).toBe('/products/mouse');
    expect(element().querySelector('article a[href^="/shops"]')).toBeNull();
    expect(element().textContent).toContain('2 / 2');
  });

  it.each([404, 400])('says that the shop does not exist on %i', async (status) => {
    http.expectOne('/api/v1/shops/s1').flush({ detail: 'x' }, { status, statusText: 'x' });
    await fixture.whenStable();
    expect(element().textContent).toContain('ไม่พบร้านค้านี้');
    http.expectNone((request) => request.url === '/api/v1/products');
  });
});
