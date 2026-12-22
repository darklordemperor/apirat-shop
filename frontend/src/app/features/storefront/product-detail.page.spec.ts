import { vi } from 'vitest';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { ProductDetail } from '../../core/api/api.models';
import { ProductDetailPageComponent } from './product-detail.page';

const PRODUCT: ProductDetail = {
  id: 'p1',
  slug: 'tee',
  name: 'Tee',
  description: 'Soft',
  imageUrl: '/product-images/tee.webp',
  optionImageUrls: { White: '/white.webp' },
  category: { id: 'c1', slug: 'fashion', name: 'Fashion' },
  shop: { id: 's1', name: 'Shop', description: '', shippingFee: 40, mall: false },
  optionGroups: [
    { name: 'Color', values: ['Black', 'White'] },
    { name: 'Size', values: ['S', 'M'] },
  ],
  variants: [
    { id: 'v1', sku: 'B-S', price: 100, optionValues: ['Black', 'S'] },
    { id: 'v2', sku: 'W-S', price: 120, optionValues: ['White', 'S'] },
    { id: 'v3', sku: 'W-M', price: 1500, optionValues: ['White', 'M'] },
  ],
};

describe('ProductDetailPageComponent', () => {
  let fixture: ComponentFixture<ProductDetailPageComponent>;
  let http: HttpTestingController;

  beforeEach(() => {
    const paramMap = convertToParamMap({ slug: 'tee' });
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap }, paramMap: of(paramMap) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ProductDetailPageComponent);
    fixture.detectChanges();
  });

  const text = (): string => fixture.nativeElement.textContent;
  const price = (): string =>
    fixture.nativeElement.querySelector('[data-testid="product-price"]').textContent.trim();
  const pick = async (label: string): Promise<void> => {
    const buttons: HTMLButtonElement[] = [...fixture.nativeElement.querySelectorAll('button')];
    buttons.find((button) => button.textContent?.trim() === label)!.click();
    await fixture.whenStable();
  };

  it('shows the price of the selected variant and says when a combination is not sold', async () => {
    http.expectOne('/api/v1/products/tee').flush(PRODUCT);
    await vi.waitFor(() =>
      http
        .expectOne((request) => request.url === '/api/v1/inventory/availability')
        .flush([{ variantId: 'v3', available: 2 }]),
    );
    await fixture.whenStable();
    expect(price()).toBe('฿100.00');
    expect(text()).toContain('สินค้าหมด');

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

  it('shows a not-found message for a missing product', async () => {
    http
      .expectOne('/api/v1/products/tee')
      .flush({ detail: 'x' }, { status: 404, statusText: 'Not Found' });
    await fixture.whenStable();
    expect(text()).toContain('ไม่พบสินค้านี้');
  });
});
