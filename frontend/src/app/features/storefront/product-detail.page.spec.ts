import { vi } from 'vitest';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { ProductDetail } from '../../core/api/api.models';
import { ShopApi } from '../../core/api/shop-api';
import { AuthStore } from '../../core/auth/auth.store';
import { ProductViewsService } from '../../core/product-views';
import { ProductDetailPageComponent } from './product-detail.page';

const PRODUCT: ProductDetail = {
  id: 'p1',
  slug: 'tee',
  name: 'Tee',
  description: 'Soft',
  imageUrl: '/product-images/tee.webp',
  optionImageUrls: { White: '/white.webp' },
  moreImageUrls: ['/back.webp'],
  videoUrl: '/clip.mp4',
  category: { id: 'c1', slug: 'shirts', name: 'Shirts', parentId: 'c0' },
  parentCategory: { id: 'c0', slug: 'fashion', name: 'Fashion', parentId: null },
  shop: {
    id: 's1',
    name: 'Shop',
    description: '',
    shippingOptions: [
      { carrier: 'OTHER', baseFee: 40, upcountryExtra: 0, remoteExtra: 0, extraKgFee: 0 },
    ],
    freeShippingFrom: null,
    mall: false,
    followers: 0,
    holiday: null,
  },
  ratingAverage: 4.5,
  ratingCount: 2,
  specs: [{ name: 'Material', value: 'Cotton' }],
  sizeChart: { measures: ['Chest', 'Length'], rows: [{ size: 'S', values: ['90', ''] }] },
  optionGroups: [
    { name: 'Color', values: ['Black', 'White'] },
    { name: 'Size', values: ['S', 'M'] },
  ],
  variants: [
    { id: 'v1', sku: 'B-S', price: 100, regularPrice: null, optionValues: ['Black', 'S'] },
    { id: 'v2', sku: 'W-S', price: 120, regularPrice: 150, optionValues: ['White', 'S'] },
    { id: 'v3', sku: 'W-M', price: 1500, regularPrice: null, optionValues: ['White', 'M'] },
  ],
  sale: { endsAt: '2026-12-31T00:00:00Z', quantity: 50, left: 20, perCustomer: 2 },
  preorderShipsOn: null,
};

describe('ProductDetailPageComponent', () => {
  let fixture: ComponentFixture<ProductDetailPageComponent>;
  let http: HttpTestingController;
  const record = vi.fn();

  beforeEach(() => {
    const paramMap = convertToParamMap({ slug: 'tee' });
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ProductViewsService, useValue: { record } },
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap }, paramMap: of(paramMap) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ProductDetailPageComponent);
    fixture.detectChanges();
  });

  const noReviews = (): void => {
    http
      .expectOne('/api/v1/products/p1/reviews?page=0')
      .flush({ items: [], page: 0, size: 10, totalItems: 0, totalPages: 0 });
    http
      .expectOne('/api/v1/products/p1/questions?page=0')
      .flush({ items: [], page: 0, size: 5, totalItems: 0, totalPages: 0 });
    http.expectOne('/api/v1/products/p1/recommendations').flush([]);
    http.expectOne('/api/v1/bundles?shopId=s1&productId=p1').flush([]);
    http.expectOne('/api/v1/coupons/offers?shopId=s1').flush([]);
  };
  const text = (): string => fixture.nativeElement.textContent;
  const price = (): string =>
    fixture.nativeElement.querySelector('[data-testid="product-price"]').textContent.trim();
  const pick = async (label: string): Promise<void> => {
    const buttons: HTMLButtonElement[] = [...fixture.nativeElement.querySelectorAll('button')];
    buttons.find((button) => button.textContent?.trim() === label)!.click();
    await fixture.whenStable();
  };

  it('says from when a pre-order is sent, and how many more the shop accepts', async () => {
    http
      .expectOne('/api/v1/products/tee')
      .flush({ ...PRODUCT, preorderShipsOn: '2027-01-31' } satisfies ProductDetail);
    await vi.waitFor(() =>
      http
        .expectOne((request) => request.url === '/api/v1/inventory/availability')
        .flush([{ variantId: 'v3', available: 2 }]),
    );
    noReviews();
    await fixture.whenStable();
    expect(text()).toContain('ร้านเริ่มส่ง 31 ม.ค. 2570');
    expect(text()).toContain('รับจองครบแล้ว');
    await pick('White');
    await pick('M');
    expect(text()).toContain('รับจองอีก 2 ชิ้น');
  });

  it('shows the price of the selected variant and says when a combination is not sold', async () => {
    http.expectOne('/api/v1/products/tee').flush(PRODUCT);
    await vi.waitFor(() =>
      http
        .expectOne((request) => request.url === '/api/v1/inventory/availability')
        .flush([{ variantId: 'v3', available: 2 }]),
    );
    noReviews();
    await fixture.whenStable();
    expect(price()).toBe('฿100.00');
    expect(text()).toContain('สินค้าหมด');
    expect(record.mock.calls).toEqual([['p1']]);

    const picture = () =>
      fixture.nativeElement.querySelector('app-product-image img').getAttribute('src');

    await pick('M');
    expect(price()).toBe('ไม่มีตัวเลือกนี้');
    expect(picture()).toBe('/product-images/tee.webp');

    await pick('White');
    expect(picture()).toBe('/white.webp');
    expect(price()).toBe('฿1,500.00');
    expect(text()).toContain('W-M');
    expect(text()).toContain('เหลือ 2 ชิ้น');
  });

  it('cannot be ordered while the shop is closed', async () => {
    const holiday = { closedFrom: '2026-12-30', opensOn: '2027-01-04', closed: true };
    http
      .expectOne('/api/v1/products/tee')
      .flush({ ...PRODUCT, shop: { ...PRODUCT.shop, holiday } });
    await vi.waitFor(() =>
      http
        .expectOne((r) => r.url === '/api/v1/inventory/availability')
        .flush([{ variantId: 'v1', available: 2 }]),
    );
    noReviews();
    await fixture.whenStable();
    expect(text()).toContain('ร้านหยุดพัก');
    const order: HTMLButtonElement[] = [...fixture.nativeElement.querySelectorAll('button')].filter(
      (button) => /ตะกร้า|ซื้อเลย/.test(button.textContent),
    );
    expect(order.map((button) => button.disabled)).toEqual([true, true]);
  });

  it('shows the picture that was chosen, until another option is', async () => {
    http.expectOne('/api/v1/products/tee').flush(PRODUCT);
    await vi.waitFor(() =>
      http.expectOne((r) => r.url === '/api/v1/inventory/availability').flush([]),
    );
    noReviews();
    await fixture.whenStable();
    const page = fixture.componentInstance;
    const thumbnails: HTMLButtonElement[] = [
      ...fixture.nativeElement.querySelectorAll('[data-testid=gallery] button'),
    ];
    expect(thumbnails.map((button) => button.getAttribute('aria-label'))).toEqual([
      'ดูรูปที่ 1',
      'ดูรูปที่ 2',
      'ดูวิดีโอ',
    ]);
    const video = () => fixture.nativeElement.querySelector('video');
    expect(video()).toBeNull();
    thumbnails[2].click();
    await fixture.whenStable();
    expect(video().getAttribute('src')).toBe('/clip.mp4');
    thumbnails[1].click();
    await fixture.whenStable();
    expect(page.pictureUrl()).toBe('/back.webp');
    expect(thumbnails[1].getAttribute('aria-pressed')).toBe('true');
    expect(video()).toBeNull();

    await pick('White');
    expect(page.pictureUrl()).toBe('/white.webp');
    // Only this one is cheaper now
    expect(price()).toContain('฿120.00');
    expect(price()).toContain('ราคาปกติ ฿150.00');
    expect(text()).toContain('เหลือ 20 จาก 50 ชิ้น');
    await pick('Black');
    expect(text()).not.toContain('Flash Sale');
  });

  it('buys exactly the chosen quantity, and only this item', async () => {
    http.expectOne('/api/v1/products/tee').flush(PRODUCT);
    await vi.waitFor(() =>
      http
        .expectOne((request) => request.url === '/api/v1/inventory/availability')
        .flush([{ variantId: 'v1', available: 5 }]),
    );
    noReviews();
    await fixture.whenStable();
    vi.spyOn(TestBed.inject(AuthStore), 'ensureLoaded').mockResolvedValue(undefined as never);
    vi.spyOn(TestBed.inject(AuthStore), 'isAuthenticated').mockReturnValue(true);
    vi.spyOn(TestBed.inject(AuthStore), 'hasRole').mockReturnValue(true);
    const api = TestBed.inject(ShopApi);
    const add = vi.spyOn(api, 'addToCart').mockResolvedValue({ shops: [] });
    const set = vi.spyOn(api, 'setCartQuantity').mockResolvedValue({ shops: [] });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    await fixture.componentInstance.buyNow(2);
    expect(add).toHaveBeenCalledWith('v1', 2);
    expect(set).toHaveBeenCalledWith('v1', 2);
    expect(navigate).toHaveBeenCalledWith(['/cart'], { queryParams: { only: 'v1' } });
  });

  it('shows the details, the size chart and where the product belongs', async () => {
    http.expectOne('/api/v1/products/tee').flush(PRODUCT);
    await vi.waitFor(() =>
      http.expectOne((r) => r.url === '/api/v1/inventory/availability').flush([]),
    );
    noReviews();
    await fixture.whenStable();
    const element: HTMLElement = fixture.nativeElement;
    const links = [...element.querySelectorAll('[data-testid="category"] a')];
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/?category=fashion',
      '/?category=shirts',
    ]);
    expect(element.querySelector('[data-testid="specs"]')?.textContent).toContain('Cotton');
    const cells = [...element.querySelectorAll('[data-testid="size-chart"] tbody tr > *')];
    expect(cells.map((cell) => cell.textContent.trim())).toEqual(['S', '90', '–']);
  });

  it('shows a not-found message for a missing product', async () => {
    http
      .expectOne('/api/v1/products/tee')
      .flush({ detail: 'x' }, { status: 404, statusText: 'Not Found' });
    await fixture.whenStable();
    expect(text()).toContain('ไม่พบสินค้านี้');
  });
});
