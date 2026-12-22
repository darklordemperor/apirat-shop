import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { CouponsPageComponent } from './coupons.page';

describe('CouponsPageComponent', () => {
  it('creates two platform coupons in a row', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { data: { issuer: 'admin' } } } },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const page = TestBed.createComponent(CouponsPageComponent).componentInstance;

    for (const code of ['FIRST', 'SECOND']) {
      page.form.patchValue({ code, discountValue: 10, expiresAt: '2027-01-31T23:59' });
      if (code === 'FIRST') {
        page.form.patchValue({ minTier: 'SILVER' });
      }
      const creating = page.create();
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne({ method: 'POST', url: '/api/v1/admin/coupons' });
      expect(request.request.body).toMatchObject({
        scope: 'ALL',
        minTier: code === 'FIRST' ? 'SILVER' : null,
        terms: { code, type: 'PRODUCT', minSpend: 0, maxDiscount: null, usageLimit: 100 },
      });
      request.flush({});
      await creating;
      expect(page.error()).toBe('');
    }
  });
});
