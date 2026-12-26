import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { LowStockComponent } from './low-stock.component';
import { axisTop } from './sales-chart.component';
import { SalesSummaryComponent } from './sales-summary.component';

describe('sales summary and low stock', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('adds up the days and names the one picked with the arrow keys', async () => {
    const fixture = TestBed.createComponent(SalesSummaryComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/seller/orders/summary?days=30').flush({
      days: [
        { date: '2026-12-01', orders: 1, sales: 150 },
        { date: '2026-12-02', orders: 2, sales: 50.5 },
      ],
      bestSellers: [{ productId: 'p1', slug: 'mug', name: 'Mug', units: 3 }],
    });
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    expect(page.querySelector('[data-testid="total-sales"]')!.textContent).toBe('฿200.50');
    expect(page.textContent).toContain('3 ชิ้น');
    const columns = [...page.querySelectorAll<HTMLElement>('[data-testid="sales-column"]')];
    expect(columns.map((column) => column.style.height)).toEqual(['75%', '25.25%']);

    const chart = page.querySelector('[role="img"]')!;
    chart.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowLeft' }));
    await fixture.whenStable();
    expect(chart.getAttribute('aria-label')).toContain('฿50.50, 2 คำสั่งซื้อ');
  });

  it('has round numbers on the axis', () => {
    expect([0, 10, 11, 199, 201, 5001].map(axisTop)).toEqual([10, 10, 20, 200, 500, 10000]);
  });

  it('warns only about products that are still for sale, sold out first', async () => {
    const fixture = TestBed.createComponent(LowStockComponent);
    fixture.detectChanges();
    const stock = (variantId: string, available: number) => ({ variantId, available });
    http
      .expectOne('/api/v1/seller/inventory/low-stock')
      .flush([stock('deleted', 0), stock('v1', 3), stock('v2', 0)]);
    const name = (variantId: string, optionLabel: string) => ({
      variantId,
      productId: 'p1',
      productName: 'Mug',
      optionLabel,
    });
    await vi.waitFor(() =>
      http
        .expectOne((request) => request.url === '/api/v1/seller/products/variants')
        .flush([name('v1', 'Red'), name('v2', 'Blue')]),
    );
    await fixture.whenStable();
    const rows = [...fixture.nativeElement.querySelectorAll('li')].map((row) => row.textContent);
    expect(rows).toHaveLength(2);
    expect(rows[0]).toMatch(/Blue[^]*สินค้าหมด/);
    expect(rows[1]).toMatch(/Red[^]*เหลือ 3 ชิ้น/);
  });
});
