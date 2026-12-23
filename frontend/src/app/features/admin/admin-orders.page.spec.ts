import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AdminOrdersPageComponent } from './admin-orders.page';

describe('AdminOrdersPageComponent', () => {
  it('finds orders by number or phone, however it was written', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminOrdersPageComponent);
    const page = fixture.componentInstance;
    const params = () => {
      fixture.detectChanges();
      const request = http.expectOne((candidate) => candidate.url === '/api/v1/admin/orders');
      request.flush({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 });
      const sent = request.request.params;
      return [sent.get('q'), sent.get('status'), sent.get('page')];
    };
    expect(params()).toEqual(['', null, '0']);

    page.page.set(2);
    page.filter('SHIPPED');
    expect(params()).toEqual(['', 'SHIPPED', '0']);
    page.search(' #A1B2C3D4 ');
    expect(params()).toEqual(['A1B2C3D4', 'SHIPPED', '0']);
    for (const phone of ['081-234-5678', '+66 81 234 5678', '0812345678']) {
      page.search(phone);
      expect(page.query()).toBe('0812345678');
    }
    // An order number may start with a zero too
    page.search('01234567');
    expect(page.query()).toBe('01234567');
    params();
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('ไม่พบคำสั่งซื้อ');
  });
});
