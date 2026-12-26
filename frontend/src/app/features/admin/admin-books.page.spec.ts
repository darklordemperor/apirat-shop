import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AdminBooksPageComponent } from './admin-books.page';

const URL = '/api/v1/admin/books';

describe('AdminBooksPageComponent', () => {
  it('shows what differs, compares again and settles with a note', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminBooksPageComponent);
    fixture.detectChanges();
    const difference = {
      id: 'd1',
      checkoutId: 'c1',
      kind: 'REFUND',
      referenceId: 'a1b2c3d4-0000-0000-0000-000000000000',
      expected: '40.00',
      found: null,
      foundAt: '2026-12-24T20:30:00Z',
    };
    http.expectOne(`${URL}/mock-payment-service`).flush([difference]);
    http.expectOne(`${URL}/inventory-service`).flush([]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('ยอดคืนเงิน');
    expect(element.textContent).toContain('40.00');
    expect(element.textContent).toContain('ตรงกันทั้งหมด');
    expect(element.querySelector('a')?.getAttribute('href')).toBe('/admin/orders?q=a1b2c3d4');

    const page = fixture.componentInstance;
    const checking = page.check();
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne(`${URL}/checks`).flush({ checkouts: 12 });
    await checking;
    expect(page.sent()).toBe(12);

    const settling = page.settle('mock-payment-service', difference, 'Paid by hand');
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne(`${URL}/mock-payment-service/d1/settle`);
    expect(request.request.body).toEqual({ note: 'Paid by hand' });
    request.flush(null);
    await settling;
    fixture.detectChanges();
    http.expectOne(`${URL}/mock-payment-service`).flush([]);
    http.expectOne(`${URL}/inventory-service`).flush([]);
    expect(page.error()).toBe('');
  });
});
