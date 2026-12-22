import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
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
  variantCount: 3,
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
      .expectOne((request) => request.url === '/api/v1/products')
      .flush({ items: [card('1'), card('2')], page: 0, size: 20, totalItems: 22, totalPages: 2 });
    await fixture.whenStable();

    const element: HTMLElement = fixture.nativeElement;
    const links = [...element.querySelectorAll('article:first-child a')];
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/products/slug-1',
      '/shops/s1',
    ]);
    expect(element.textContent).toContain('3 ตัวเลือก');

    const next = [...element.querySelectorAll('button')].find((b) =>
      b.textContent?.includes('ถัดไป'),
    );
    next!.click();
    expect(navigate).toHaveBeenCalledWith(
      [],
      expect.objectContaining({ queryParams: { page: 1 } }),
    );
  });
});
