import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AdminOverviewPageComponent } from './admin-overview.page';

describe('AdminOverviewPageComponent', () => {
  it('counts what waits, and says so when a service does not answer', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminOverviewPageComponent);
    fixture.detectChanges();
    const overview = (service: string) =>
      http.expectOne(`/api/v1/admin/overview/${service}?days=30`);
    overview('order-service').flush({
      days: [
        { date: '2026-12-25', orders: 2, sales: 300 },
        { date: '2026-12-26', orders: 1, sales: 50 },
      ],
      bestShops: [{ shopId: 's1', name: 'Best', orders: 3, sales: 350 }],
      disputedReturns: 4,
    });
    overview('catalog-service').flush({
      shops: 12,
      newShops: 2,
      products: 1500,
      mallApplications: 1,
      contentReports: 0,
      chatReports: 0,
    });
    overview('user-service').flush({}, { status: 503, statusText: 'x' });
    http.expectOne('/api/v1/admin/books/mock-payment-service').flush([{}]);
    http.expectOne('/api/v1/admin/books/inventory-service').flush([{}, {}]);
    const letters = http.match((r) => r.url.startsWith('/api/v1/admin/dead-letters/'));
    expect(letters).toHaveLength(5);
    letters[0].flush({}, { status: 503, statusText: 'x' });
    letters.slice(1).forEach((request) => request.flush([{}]));
    await fixture.whenStable();

    const element: HTMLElement = fixture.nativeElement;
    const waiting = Object.fromEntries(
      [...element.querySelectorAll('[data-testid=waiting]')].map((link) => [
        link.getAttribute('href'),
        link.querySelector('span:last-child')!.textContent.trim(),
      ]),
    );
    expect(waiting).toEqual({
      '/admin/seller-applications': 'โหลดไม่ได้',
      '/admin/mall': '1',
      '/admin/returns': '4',
      '/admin/content-reports': '0',
      '/admin/chat-reports': '0',
      '/admin/books': '3',
      '/admin/dead-letters': 'โหลดไม่ได้',
    });
    const figures = element.querySelector('dl')!.textContent.replace(/\s+/g, ' ');
    expect(figures).toContain('฿350.00');
    expect(figures).toContain('1,500');
    expect(element.querySelector('a[href="/shops/s1"]')!.textContent).toBe('Best');
  });
});
