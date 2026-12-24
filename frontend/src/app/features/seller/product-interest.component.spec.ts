import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { ProductInterestComponent } from './product-interest.component';

describe('ProductInterestComponent', () => {
  it('puts views, carts and orders together, and finds what is only looked at', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ProductInterestComponent);
    fixture.componentRef.setInput('days', 7);
    fixture.detectChanges();
    const product = (productId: string, views: number) => ({
      productId,
      slug: productId,
      name: productId,
      views,
    });
    http
      .expectOne('/api/v1/seller/products/views?days=7')
      .flush({ total: 1200, products: [product('mug', 800), product('lamp', 300)] });
    await vi.waitFor(() =>
      http.expectOne('/api/v1/seller/orders/interest?days=7&productIds=mug&productIds=lamp').flush({
        total: { carted: 100, bought: 30 },
        products: [{ productId: 'mug', carted: 90, bought: 28 }],
      }),
    );
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    expect(page.querySelector('[data-testid=interest-total]')!.textContent).toMatch(
      /1,200[^]*100[^]*8.3%[^]*30[^]*2.5%/,
    );
    const rows = () =>
      [...page.querySelectorAll('[data-testid=interest-row]')].map((row) =>
        [...row.querySelectorAll('td')].map((cell) => cell.textContent.trim()),
      );
    expect(rows()).toEqual([
      ['mug', '800', '90', '28', '3.5%'],
      ['lamp', '300', '0', '0', '0%'],
    ]);
    page.querySelector('input')!.click();
    await fixture.whenStable();
    expect(rows().map(([name]) => name)).toEqual(['lamp']);
    expect(fixture.componentInstance.share(3, 2)).toBe('–');
  });
});
