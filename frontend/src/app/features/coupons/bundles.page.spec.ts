import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BundlesPageComponent } from './bundles.page';

describe('BundlesPageComponent', () => {
  it('creates a set of picked products, and a promotion for the whole shop', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(BundlesPageComponent);
    const page = fixture.componentInstance;
    const settle = async () => {
      await new Promise((resolve) => setTimeout(resolve));
      fixture.detectChanges();
    };
    fixture.detectChanges();
    http.expectOne('/api/v1/seller/shop').flush({ id: 's1' });
    http.expectOne('/api/v1/seller/bundles').flush([
      {
        bundle: { id: 'b1', name: 'Pair', kind: 'SET', productIds: ['p1', 'p2'], percent: 20 },
        active: true,
        orders: 3,
        discount: 150,
      },
    ]);
    await settle();
    const row = fixture.nativeElement.querySelector('[data-testid=managed-bundle]').textContent;
    expect(row).toContain('ซื้อครบชุด ลด 20%');
    expect(row).toContain('ใช้ใน 3 คำสั่งซื้อ · ลดไปแล้ว ฿150.00');
    const products = [1, 2].map((n) => ({ id: `p${n}`, name: `P${n}`, imageUrl: null }));
    http
      .expectOne((r) => r.url === '/api/v1/products' && r.params.get('shopId') === 's1')
      .flush({ items: products });
    await settle();

    // A number of units that is left over from the other kind does not matter
    page.form.patchValue({ name: ' Two ', kind: 'SET', expiresAt: '2099-01-31T23:59' });
    page.form.patchValue({ minQuantity: null });
    const pick = () => fixture.nativeElement.querySelector('[data-testid=product-offer] button');
    pick().click();
    await page.create();
    expect(page.error()).toBe('เลือกสินค้าในชุด 2–5 อย่าง');
    fixture.detectChanges();
    pick().click();
    const creating = page.create();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'POST', url: '/api/v1/seller/bundles' });
    expect(request.request.body).toEqual({
      name: 'Two',
      kind: 'SET',
      productIds: ['p1', 'p2'],
      minQuantity: null,
      percent: 10,
      startsAt: null,
      expiresAt: new Date('2099-01-31T23:59').toISOString(),
    });
    request.flush({});
    await creating;
    expect(page.picked()).toEqual([]);

    page.form.patchValue({ name: 'All', expiresAt: '2099-01-31T23:59', percent: 91 });
    await page.create();
    expect(page.error()).toBe('กรุณากรอกข้อมูลโปรโมชันให้ครบและถูกต้อง');
    page.form.patchValue({ percent: 5 });
    const second = page.create();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const whole = http.expectOne({ method: 'POST', url: '/api/v1/seller/bundles' });
    expect(whole.request.body).toMatchObject({ kind: 'QUANTITY', productIds: [], minQuantity: 2 });
    whole.flush({});
    await second;
    expect(page.error()).toBe('');
  });
});
