import { HttpRequest, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { StorefrontPageComponent } from './storefront.page';

const card = (id: string) => ({
  id,
  slug: `slug-${id}`,
  name: `Product ${id}`,
  imageUrl: null,
  shopId: 's1',
  shopName: 'Tech Hub',
  mall: false,
  minPrice: 100,
  maxPrice: 250,
  regularMinPrice: 120,
  onSale: true,
  sale: { endsAt: '2099-01-01T00:00:00Z', quantity: null, left: null, perCustomer: null },
  variantCount: 3,
  ratingAverage: null,
  ratingCount: 0,
});

describe('StorefrontPageComponent', () => {
  it('links each card to its product and its shop, and pages through the URL', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(StorefrontPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/categories').flush([]);
    http
      .expectOne('/api/v1/banners')
      .flush([
        { id: 'b1', title: 'Sale', link: '/?category=fashion&sort=popular', imageUrl: '/b1' },
      ]);
    const isFlashSale = (request: HttpRequest<unknown>) => request.params.has('flash');
    http.expectOne(isFlashSale).flush({
      items: [
        {
          ...card('9'),
          sale: { endsAt: '2099-01-01T00:00:00Z', quantity: 50, left: 20, perCustomer: 1 },
        },
      ],
      totalItems: 1,
    });
    http
      .expectOne((request) => request.url === '/api/v1/products' && !isFlashSale(request))
      .flush({ items: [card('1'), card('2')], page: 0, size: 20, totalItems: 22, totalPages: 2 });

    const element: HTMLElement = fixture.nativeElement;
    const stock = await vi.waitFor(() =>
      http.expectOne((request) => request.url === '/api/v1/inventory/in-stock'),
    );
    const banners = [...element.querySelectorAll('[data-testid="banners"] a')];
    expect(banners.map((link) => link.getAttribute('href'))).toEqual([
      '/?category=fashion&sort=popular',
    ]);
    expect(element.querySelectorAll('h1')).toHaveLength(1);
    const flashSale = element.querySelector('[data-testid="flash-sale"]');
    expect(flashSale?.textContent).toContain('Product 9');
    expect(flashSale?.textContent).toContain('เหลือ 20 จาก 50 ชิ้น');
    // Nothing is called sold out before the stock is known
    expect(element.querySelectorAll('article')).toHaveLength(2);
    expect(element.querySelector('[data-testid="sold-out"]')).toBeNull();
    expect(stock.request.params.getAll('productIds')).toEqual(['1', '2']);
    stock.flush(['1']);
    await fixture.whenStable();
    const soldOut = element.querySelectorAll('[data-testid="sold-out"]');
    expect(soldOut).toHaveLength(1);
    expect(soldOut[0].closest('article')?.textContent).toContain('Product 2');

    const links = [...element.querySelectorAll('article:first-child a')];
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/products/slug-1',
      '/shops/s1',
    ]);
    expect(element.textContent).toContain('3 ตัวเลือก');
    expect(element.querySelector('article app-regular-price')?.textContent).toContain('฿120.00');
    // Nobody needs to know about a sale of something that is sold out
    const onSale = element.querySelectorAll('[data-testid="on-sale"]');
    expect(onSale).toHaveLength(1);
    expect(onSale[0].closest('article')?.textContent).toContain('Product 1');

    const next = [...element.querySelectorAll('button')].find((b) =>
      b.textContent?.includes('ถัดไป'),
    );
    next!.click();
    expect(navigate).toHaveBeenCalledWith(
      [],
      expect.objectContaining({ queryParams: { page: 1 } }),
    );
  });

  it('passes the filters in the address on, and only those the catalog knows', () => {
    const query = convertToParamMap({
      category: 'fashion',
      ready: 'true',
      minStars: '4',
      option: ['Size:M', 'broken', 'Size:L'],
      sort: 'BEST_SELLING',
      maxPrice: 'cheap',
    });
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: { queryParamMap: of(query), snapshot: { queryParamMap: query } },
        },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(StorefrontPageComponent);
    fixture.detectChanges();

    const products = http.expectOne((request) => request.url === '/api/v1/products').request.params;
    expect(products.toString()).toBe(
      'category=fashion&ready=true&minStars=4&page=0&size=20&option=Size:M&option=Size:L&sort=BEST_SELLING',
    );
    const options = http.expectOne((request) => request.url.endsWith('/options')).request.params;
    expect(options.toString()).toBe('category=fashion&ready=true&minStars=4');

    fixture.componentInstance.clearFilters();
    const cleared = navigate.mock.calls[0][1]!.queryParams!;
    expect(Object.keys(cleared)).toEqual(expect.arrayContaining(['option', 'ready', 'minStars']));
    expect(Object.values(cleared).every((value) => value === null)).toBe(true);
  });
});
